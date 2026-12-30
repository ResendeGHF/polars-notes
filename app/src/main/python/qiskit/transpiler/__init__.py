"""Transpiler compatibility helpers (circuit copies with basic validation)."""

from __future__ import annotations

from ..circuit import QuantumCircuit


def transpile(circuits, backend=None, basis_gates=None, coupling_map=None,
              backend_properties=None, initial_layout=None, layout_method=None,
              routing_method=None, translation_method=None, scheduling_method=None,
              instruction_durations=None, device_properties=None, approximation_degree=1.0,
              timing_constraints=None, seed_transpiler=None, optimization_level=1,
              callback=None, output_name=None, layout_method_undefined=None, **kwargs):
    single = isinstance(circuits, QuantumCircuit)
    items = [circuits] if single else list(circuits)
    out = []
    for qc in items:
        if not isinstance(qc, QuantumCircuit):
            raise TypeError("transpile expects QuantumCircuit objects")
        copied = qc.copy(name=output_name or qc.name)
        if optimization_level is not None and int(optimization_level) > 0:
            # Remove adjacent barriers for a cleaner result; keep semantics intact.
            copied.data = [inst for inst in copied.data if inst.operation.name != "barrier"]
        out.append(copied)
    return out[0] if single else out


class PassManager:
    def __init__(self, passes=None, max_iteration=1000, callback=None, **kwargs):
        self.passes = list(passes or [])

    def run(self, circuits, output_name=None):
        single = isinstance(circuits, QuantumCircuit)
        items = [circuits] if single else list(circuits)
        result = []
        for qc in items:
            cur = qc.copy(name=output_name or qc.name)
            for p in self.passes:
                try:
                    cur = p(cur)
                except TypeError:
                    p.run(cur)
            result.append(cur)
        return result[0] if single else result

    def append(self, passes):
        if isinstance(passes, (list, tuple)):
            self.passes.extend(passes)
        else:
            self.passes.append(passes)

    def __call__(self, circuit):
        return self.run(circuit)
