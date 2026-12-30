"""Bundled pure-Python Qiskit-compatible SDK and statevector simulator.

Polars ships this read-only compatibility layer so notes can run common Qiskit/Aer workflows
offline on Android without a native Qiskit wheel. It implements QuantumCircuit, the standard
gate set, Statevector/Operator/DensityMatrix, AerSimulator/qiskit_aer, Sampler/Estimator,
OpenQASM 2 subset and plotting helpers on top of the bundled NumPy/SciPy/Matplotlib stack.
"""

from __future__ import annotations

from . import circuit, exception, primitives, providers, qasm2, quantum_info, result, transpiler, visualization
from .circuit import (
    AncillaRegister,
    Barrier,
    CircuitInstruction,
    ClassicalRegister,
    Clbit,
    Gate,
    Instruction,
    Measure,
    Parameter,
    ParameterExpression,
    ParameterVector,
    QuantumCircuit,
    QuantumRegister,
    Qubit,
    Reset,
    from_qasm2,
    to_qasm2,
)
from .exception import CircuitError, QiskitBackendError, QiskitError
from .primitives import Estimator, EstimatorResult, Sampler, SamplerResult
from .providers import Backend, BackendV1, BackendV2, Job, JobStatus, JobV1
from .quantum_info import DensityMatrix, Operator, Statevector, state_fidelity
from .result import Counts, ExperimentResult, ExperimentResultData, Result
from .transpiler import PassManager, transpile
from .visualization import circuit_drawer, plot_bloch_multivector, plot_histogram

__version__ = "1.3.0"


def assemble(experiments, backend=None, shots=1024, memory=False, **run_config):
    """Return a lightweight run-config wrapper accepted by execute()."""
    def _run(backend_obj, **kwargs):
        return backend_obj.run(experiments, shots=shots, memory=memory, **{**run_config, **kwargs})
    return _Assembled(experiments, _run)


class _Assembled:
    def __init__(self, experiments, runner):
        self.experiments = experiments
        self._runner = runner

    def run(self, backend, **kwargs):
        return self._runner(backend, **kwargs)


def execute(experiments, backend=None, shots=None, memory=None, **kwargs):
    """Execute circuits on a backend/simulator and return a Job."""
    from .transpiler import transpile as _transpile
    if backend is None:
        from qiskit_aer import AerSimulator
        backend = AerSimulator()
    elif isinstance(backend, str):
        backend = Aer.get_backend(backend)
    elif not hasattr(backend, "run") and hasattr(backend, "get_backend"):
        backend = backend.get_backend(None)
    if hasattr(backend, "run"):
        if isinstance(experiments, _Assembled):
            return experiments.run(backend)
        circuits = experiments
        call_kwargs = dict(kwargs)
        if shots is not None:
            call_kwargs["shots"] = shots
        if memory is not None:
            call_kwargs["memory"] = memory
        return backend.run(circuits, **call_kwargs)
    raise QiskitError("execute() requires a backend with run()")


# Lazy Aer/AerSimulator wrappers so importing qiskit does not eagerly import qiskit_aer loops.
class _AerProxy:
    def get_backend(self, name=None, **kwargs):
        from qiskit_aer import Aer
        return Aer.get_backend(name, **kwargs)

    def backends(self, name=None, **kwargs):
        from qiskit_aer import Aer
        return Aer.backends(name, **kwargs)


Aer = _AerProxy()
BasicAer = Aer


def __getattr__(name):
    if name in ("AerSimulator", "AerProvider", "AerJob"):
        from qiskit_aer import __dict__ as aer_dict
        return aer_dict[name]
    if name == "Aer":
        return Aer
    raise AttributeError(name)
