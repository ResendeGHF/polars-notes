"""Common circuit-library building blocks (QFT and friends)."""

from __future__ import annotations

import math

from .. import QuantumCircuit


class QFT(QuantumCircuit):
    """Quantum Fourier Transform circuit over [num_qubits] qubits."""

    def __init__(self, num_qubits, approximation_degree=0, do_swaps=True,
                 inverse=False, insert_barriers=False, name="QFT", **kwargs):
        super().__init__(num_qubits, name=name)
        n = int(num_qubits)
        if inverse:
            for j in range(n - 1, -1, -1):
                for k in range(n - 1, j, -1):
                    self.cp(-math.pi / (2 ** (k - j)), k, j)
                self.h(j)
            if do_swaps:
                for j in range(n // 2):
                    self.swap(j, n - 1 - j)
        else:
            if do_swaps:
                for j in range(n // 2):
                    self.swap(j, n - 1 - j)
            for j in range(n):
                self.h(j)
                for k in range(j + 1, n):
                    self.cp(math.pi / (2 ** (k - j)), k, j)
            if insert_barriers:
                self.barrier()
        self._approx_degree = approximation_degree
        self._do_swaps = do_swaps
        self._inverse = inverse

    def inverse(self):
        return QFT(self.num_qubits, approximation_degree=self._approx_degree,
                   do_swaps=self._do_swaps, inverse=not self._inverse)


class QFTGate(QFT):
    pass


class RealAmplitudes(QuantumCircuit):
    """Simple layered hardware-efficient real-amplitude ansatz."""

    def __init__(self, num_qubits, entanglement="full", reps=3, parameter_prefix="θ", **kwargs):
        super().__init__(num_qubits)
        from .. import ParameterVector
        self._params = ParameterVector(parameter_prefix, num_qubits * (int(reps) + 1))
        idx = 0
        for r in range(int(reps) + 1):
            for q in range(self.num_qubits):
                self.ry(self._params[idx], q)
                idx += 1
            if r < int(reps):
                if entanglement == "linear":
                    for q in range(self.num_qubits - 1):
                        self.cx(q, q + 1)
                elif entanglement == "circular":
                    for q in range(self.num_qubits):
                        self.cx(q, (q + 1) % self.num_qubits)
                elif entanglement == "full":
                    for q in range(self.num_qubits):
                        for j in range(q + 1, self.num_qubits):
                            self.cx(q, j)
                elif entanglement == "reverse_linear":
                    for q in range(self.num_qubits - 1, 0, -1):
                        self.cx(q, q - 1)

    @property
    def parameters(self):
        return list(getattr(self, "_params", []))


class EfficientSU2(RealAmplitudes):
    """Hardware-efficient SU(2) layered ansatz (RY + RZ rotations)."""

    def __init__(self, num_qubits, su2_gates=None, entanglement="full", reps=3,
                 skip_final_rotation_layer=False, parameter_prefix="θ", **kwargs):
        QuantumCircuit.__init__(self, num_qubits)
        from .. import ParameterVector
        layers = int(reps) + (0 if skip_final_rotation_layer else 1)
        self._params = ParameterVector(parameter_prefix, 2 * num_qubits * layers)
        idx = 0
        for r in range(layers):
            for q in range(self.num_qubits):
                self.ry(self._params[idx], q); idx += 1
                self.rz(self._params[idx], q); idx += 1
            if r < layers - 1:
                if entanglement == "linear":
                    for q in range(self.num_qubits - 1):
                        self.cx(q, q + 1)
                elif entanglement == "circular":
                    for q in range(self.num_qubits):
                        self.cx(q, (q + 1) % self.num_qubits)
                elif entanglement == "full":
                    for q in range(self.num_qubits):
                        for j in range(q + 1, self.num_qubits):
                            self.cx(q, j)

    @property
    def parameters(self):
        return list(getattr(self, "_params", []))
