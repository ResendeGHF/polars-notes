"""Small reference Sampler/Estimator primitives for the bundled Qiskit layer."""

from __future__ import annotations

import uuid

import numpy as np

from ._simulator import simulate, statevector_for_circuit
from .circuit import QuantumCircuit
from .providers import Job, JobStatus
from .quantum_info import Operator, Statevector


class PrimitiveJob(Job):
    def __init__(self, fn, job_id=None):
        super().__init__(result=None, job_id=job_id or uuid.uuid4().hex, status=JobStatus.INITIALIZING)
        self._fn = fn
        self._result_cache = None

    def result(self, timeout=None):
        if self._result_cache is None:
            self._result_cache = self._fn()
            self._status = JobStatus.DONE
        return self._result_cache


class SamplerResult:
    def __init__(self, quasi_dists=None, metadata=None):
        self.quasi_dists = list(quasi_dists or [])
        self.metadata = list(metadata or [])

    def __repr__(self):
        return f"SamplerResult(quasi_dists={self.quasi_dists!r})"


class EstimatorResult:
    def __init__(self, values=None, metadata=None):
        self.values = np.asarray(values if values is not None else [], dtype=float)
        self.metadata = list(metadata or [])

    def __repr__(self):
        return f"EstimatorResult(values={self.values!r})"


class Sampler:
    def __init__(self, **options):
        self.options = dict(options)

    def run(self, circuits, parameter_values=None, shots=None, **kwargs):
        single = isinstance(circuits, QuantumCircuit)
        items = [circuits] if single else list(circuits)
        def compute():
            dists = []
            metas = []
            for i, qc in enumerate(items):
                circuit = qc
                if parameter_values is not None:
                    values = parameter_values if not isinstance(parameter_values, list) else (
                        parameter_values[i] if len(parameter_values) > i else parameter_values[0] if parameter_values else None
                    )
                    if values is not None:
                        params = circuit.parameters
                        if len(params) == len(values):
                            circuit = circuit.assign_parameters(dict(zip(params, values)))
                data = simulate(circuit, shots=int(shots or 1024))
                counts = data.get("counts", {})
                total = sum(counts.values())
                dist = {int(k, 2): v / total for k, v in counts.items()} if total else {}
                dists.append(dist)
                metas.append({"shots": int(shots or 1024)})
            return SamplerResult(dists, metas)
        return PrimitiveJob(compute)


class Estimator:
    def __init__(self, **options):
        self.options = dict(options)

    def run(self, circuits, observables, parameter_values=None, **kwargs):
        single = isinstance(circuits, QuantumCircuit)
        c_list = [circuits] if single else list(circuits)
        o_list = [observables] if isinstance(observables, (Operator, str)) else list(observables)
        def compute():
            values = []
            metas = []
            for qc in c_list:
                circuit = qc
                if parameter_values is not None:
                    vals = parameter_values
                    if vals and isinstance(vals[0], (list, tuple)):
                        vals = vals[0]
                    if vals is not None:
                        params = circuit.parameters
                        if len(params) == len(vals):
                            circuit = circuit.assign_parameters(dict(zip(params, vals)))
                sv = Statevector(statevector_for_circuit(circuit))
                obs = o_list[0] if len(o_list) == 1 and len(c_list) > 1 else None
                for i, _ in enumerate(c_list):
                    this_obs = obs if obs is not None else o_list[i]
                    oper = this_obs if isinstance(this_obs, Operator) else Operator(this_obs)
                    if oper.shape[0] != sv.data.size:
                        raise ValueError("Observable size does not match circuit statevector")
                    values.append(float(np.real(sv.expectation_value(oper))))
                    metas.append({})
            return EstimatorResult(values, metas)
        return PrimitiveJob(compute)


StatevectorSampler = Sampler
StatevectorEstimator = Estimator
