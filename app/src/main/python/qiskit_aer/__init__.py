"""Pure-Python qiskit-aer compatible statevector simulator.

Bundled read-only with Polars because upstream qiskit-aer ships native C++ extensions with no
Android wheel. Provides AerSimulator, AerProvider, Aer.get_backend and AerJob with the common
run/result/get_counts/get_statevector workflow for circuits up to 18 qubits.
"""

from __future__ import annotations

import uuid

import numpy as np

from qiskit._simulator import MAX_QUBITS, simulate
from qiskit.circuit import QuantumCircuit
from qiskit.exception import QiskitBackendError, QiskitError
from qiskit.providers import BackendV2, Job, JobStatus
from qiskit.quantum_info import Statevector
from qiskit.result import Counts, ExperimentResult, ExperimentResultData, Result

__version__ = "0.15.0"


class AerJob(Job):
    def __init__(self, backend, circuits, options, job_id=None):
        super().__init__(result=None, job_id=job_id, status=JobStatus.INITIALIZING)
        self._backend = backend
        self._circuits = circuits
        self._options = dict(options)
        self._result_cache = None

    def result(self, timeout=None):
        if self._result_cache is None:
            self._result_cache = self._backend._run_sync(self._circuits, self._options)
            self._status = JobStatus.DONE
        return self._result_cache

    def status(self):
        if self._result_cache is not None:
            return JobStatus.DONE
        return self._status

    def submit(self):
        self._status = JobStatus.RUNNING
        return self


class AerSimulator(BackendV2):
    """Statevector simulator implementing the commonly used AerSimulator API."""

    def __init__(self, configuration=None, properties=None, **options):
        name = "aer_simulator"
        if isinstance(configuration, dict):
            name = configuration.get("backend_name", name)
        super().__init__(name=name, num_qubits=int(options.get("n_qubits", 30)))
        self._options = dict(options)
        self._configuration = configuration or {}
        self._properties = properties

    @classmethod
    def from_backend(cls, backend, **options):
        return cls(**options)

    def available_methods(self):
        return ("statevector", "automatic")

    def configuration(self):
        return dict({
            "backend_name": self.name(),
            "backend_version": __version__,
            "n_qubits": self.num_qubits,
            "basis_gates": [
                "id", "x", "y", "z", "h", "s", "sdg", "t", "tdg", "sx", "sxdg",
                "rx", "ry", "rz", "p", "u", "u1", "u2", "u3", "cx", "cy", "cz", "ch",
                "crx", "cry", "crz", "cp", "cu", "swap", "iswap", "rxx", "ryy", "rzz",
                "rzx", "ccx", "cswap", "mcx",
            ],
            "simulator": True,
            "local": True,
        }, **self._configuration)

    def properties(self):
        return self._properties

    def options(self):
        return dict(self._options)

    def set_options(self, **fields):
        self._options.update(fields)

    def _run_sync(self, circuits, options):
        opts = dict(self._options)
        opts.update(options)
        shots = int(opts.get("shots", 1024))
        seed = opts.get("seed_simulator", None)
        memory = bool(opts.get("memory", False))
        initial_state = opts.get("initial_statevector", None)
        if isinstance(initial_state, Statevector):
            initial_state = initial_state.data
        results = []
        for circuit in circuits:
            if not isinstance(circuit, QuantumCircuit):
                raise QiskitBackendError("AerSimulator.run expects QuantumCircuit objects")
            data_dict = simulate(circuit, shots=shots, seed_simulator=seed, memory=memory, initial_state=initial_state)
            kwargs = {}
            if "counts" in data_dict:
                kwargs["counts"] = Counts(data_dict["counts"])
            if "memory" in data_dict:
                kwargs["memory"] = list(data_dict["memory"])
            if "statevector" in data_dict:
                kwargs["statevector"] = Statevector(data_dict["statevector"])
            data = ExperimentResultData(**kwargs)
            header = {"name": circuit.name or f"circuit-{len(results)}", "creg_sizes": [
                [r.name, r.size] for r in circuit.cregs
            ], "qreg_sizes": [[r.name, r.size] for r in circuit.qregs], "memory_slots": circuit.num_clbits}
            results.append(ExperimentResult(data=data, shots=shots, success=True, status="DONE", header=header))
        return Result(
            results,
            backend_name=self.name(),
            backend_version=__version__,
            job_id=uuid.uuid4().hex,
            success=True,
            status="COMPLETED",
        )

    def run(self, circuits, shots=None, memory=None, seed_simulator=None, **run_options):
        if isinstance(circuits, QuantumCircuit):
            circuit_list = [circuits]
        else:
            circuit_list = list(circuits)
        options = dict(run_options)
        if shots is not None:
            options["shots"] = shots
        if memory is not None:
            options["memory"] = memory
        if seed_simulator is not None:
            options["seed_simulator"] = seed_simulator
        return AerJob(self, circuit_list, options)

    def statevector(self, circuit, **kwargs):
        result = self.run(circuit, shots=1, **kwargs).result()
        sv = result.get_statevector()
        if sv is None:
            raise QiskitBackendError("No statevector available")
        return sv


class AerProvider:
    def __init__(self):
        self._backends = {
            "aer_simulator": AerSimulator(),
            "aer_simulator_statevector": AerSimulator(name="aer_simulator_statevector"),
            "statevector_simulator": AerSimulator(name="statevector_simulator"),
            "qasm_simulator": AerSimulator(name="qasm_simulator"),
        }

    def get_backend(self, name=None, **kwargs):
        if name is None:
            return self._backends["aer_simulator"]
        key = str(name)
        if key in self._backends:
            return self._backends[key]
        if key in ("aer_simulator_statevector", "statevector_simulator", "qasm_simulator", "automatic"):
            return AerSimulator(name=key, **kwargs)
        raise QiskitBackendError(f"Unknown Aer backend {name!r}")

    def backends(self, name=None, **kwargs):
        if name is not None:
            try:
                return [self.get_backend(name)]
            except QiskitBackendError:
                return []
        return list(self._backends.values())


Aer = AerProvider()


def __getattr__(name):
    if name.startswith("__"):
        raise AttributeError(name)
    raise AttributeError(name)
