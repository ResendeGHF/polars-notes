"""Quantum information helpers: Statevector, Operator, DensityMatrix."""

from __future__ import annotations

import math

import numpy as np

from ..circuit import Gate, Instruction, QuantumCircuit, _gate_matrix_ext
from ..exception import CircuitError, QiskitError
from ..result import Counts


class Statevector:
    """Dense statevector with the common Qiskit Statevector helpers."""

    def __init__(self, data, dims=None, **kwargs):
        if isinstance(data, Statevector):
            self._data = data.data.copy()
            self._dims = tuple(data._dims)
            return
        if isinstance(data, QuantumCircuit):
            from .._simulator import statevector_for_circuit
            self._data = np.asarray(statevector_for_circuit(data), dtype=complex).reshape(-1)
            self._dims = tuple([2] * data.num_qubits)
            return
        if isinstance(data, str):
            data = self._from_label_array(data)
        if isinstance(data, (list, tuple)) and data and isinstance(data[0], (list, tuple)):
            arr = np.asarray(data, dtype=complex).reshape(-1)
        else:
            arr = np.asarray(data, dtype=complex).reshape(-1)
        if arr.size == 0 or (arr.size & (arr.size - 1)) != 0:
            raise CircuitError("Statevector data length must be a power of two")
        self._data = arr.copy()
        if dims is None:
            n = int(round(math.log2(arr.size)))
            self._dims = tuple([2] * n)
        elif isinstance(dims, int):
            if dims <= 0:
                raise CircuitError("dims must be positive")
            self._dims = (dims,) * int(round(math.log2(arr.size) / math.log2(dims))) if dims > 1 else (arr.size,)
        else:
            self._dims = tuple(int(d) for d in dims)
        if self._dims and int(np.prod(self._dims)) != arr.size:
            # A single subsystem dims argument larger than two is accepted when it matches total dimension.
            if len(self._dims) == 1 and self._dims[0] == arr.size:
                pass
            else:
                raise CircuitError("Statevector dims do not match data")

    @staticmethod
    def _from_label_array(label):
        s = str(label).replace(" ", "")
        if not s or any(c not in "01+-" for c in s):
            # Also allow '+'/'-' in computational basis for convenience.
            if not s or any(c not in "01" for c in s):
                raise CircuitError(f"Invalid statevector label {label!r}")
        if set(s) <= {"0", "1"}:
            dim = 1 << len(s)
            arr = np.zeros(dim, dtype=complex)
            arr[int(s, 2)] = 1.0
            return arr
        # Tensor product of |+> and |-> factors for labels containing +/-.
        vec = np.array([1.0 + 0j])
        for ch in reversed(s):
            if ch == "0":
                factor = np.array([1.0, 0.0], dtype=complex)
            elif ch == "1":
                factor = np.array([0.0, 1.0], dtype=complex)
            elif ch == "+":
                factor = np.array([1.0, 1.0], dtype=complex) / math.sqrt(2)
            elif ch == "-":
                factor = np.array([1.0, -1.0], dtype=complex) / math.sqrt(2)
            else:
                raise CircuitError(f"Invalid label {label!r}")
            vec = np.kron(vec, factor)
        return vec

    @classmethod
    def from_label(cls, label):
        return cls(cls._from_label_array(label))

    @classmethod
    def from_int(cls, i, dims=None):
        n = 0
        if dims is None:
            dim = 1
            while dim <= int(i):
                dim <<= 1
                n += 1
            if n == 0:
                n = 1
        elif isinstance(dims, int):
            n = int(dims)
            dim = 1 << n
        else:
            dims = tuple(int(d) for d in dims)
            dim = int(np.prod(dims))
        if int(i) < 0 or int(i) >= dim:
            raise CircuitError("Basis-state index out of range")
        arr = np.zeros(dim, dtype=complex)
        arr[int(i)] = 1.0
        return cls(arr, dims=dims if isinstance(dims, int) else dims)

    @classmethod
    def from_instruction(cls, instruction):
        if isinstance(instruction, QuantumCircuit):
            return cls(instruction)
        if isinstance(instruction, Gate):
            mat = instruction.to_matrix()
            # Use the first column (action on |0...0>).
            return cls(mat[:, 0])
        raise CircuitError("Cannot create Statevector from this instruction")

    @property
    def data(self):
        return self._data

    @property
    def shape(self):
        return (self._data.size,)

    @property
    def num_qubits(self):
        return int(round(math.log2(self._data.size)))

    def dims(self):
        return self._dims

    def dim(self):
        return self._dims

    def __len__(self):
        return self._data.size

    def __array__(self, dtype=None):
        return np.asarray(self._data, dtype=dtype) if dtype is not None else self._data.copy()

    def __getitem__(self, item):
        return self._data[item]

    def __iter__(self):
        return iter(self._data)

    def __repr__(self):
        return "Statevector(" + np.array2string(self._data, precision=6) + ")"

    def __str__(self):
        return repr(self)

    def _repr_markdown_(self):
        probs = self.probabilities()
        order = np.argsort(-probs)[:16]
        n = max(self.num_qubits, 1)
        lines = ["| Basis state | Amplitude | Probability |", "| --- | --- | ---: |"]
        for i in order:
            amp = self._data[int(i)]
            if abs(amp) < 1e-12:
                continue
            lines.append(f"| `{format(int(i), f'0{n}b')}` | `{amp.real:.4f}{amp.imag:+.4f}j` | {probs[int(i)]:.4f} |")
        return "\n".join(lines)

    def is_valid(self, atol=1e-8):
        return bool(abs(np.vdot(self._data, self._data).real - 1.0) <= atol)

    def conjugate(self):
        return Statevector(np.conj(self._data), dims=self._dims)

    def inner(self, other):
        other = other if isinstance(other, Statevector) else Statevector(other)
        return complex(np.vdot(self._data, other.data))

    def probabilities(self):
        probs = np.abs(self._data) ** 2
        total = float(probs.sum())
        return probs / total if total > 0 else probs

    def probabilities_dict(self, qargs=None):
        probs = self.probabilities()
        n = self.num_qubits
        if qargs is not None:
            indices = [qargs] if isinstance(qargs, int) else list(qargs)
            out = {}
            for i, p in enumerate(probs):
                if abs(p) < 1e-15:
                    continue
                key = "".join(str((i >> q) & 1) for q in reversed(indices))
                out[key] = out.get(key, 0.0) + float(p)
            return out
        return {format(i, f"0{n}b"): float(p) for i, p in enumerate(probs) if abs(p) > 1e-15}

    def to_dict(self):
        return {format(i, f"0{self.num_qubits}b"): complex(v) for i, v in enumerate(self._data)}

    def sample_counts(self, shots=1024, seed=None):
        rng = np.random.default_rng(seed)
        probs = self.probabilities()
        samples = rng.choice(self._data.size, size=int(shots), p=probs) if probs.sum() > 0 else np.zeros(int(shots), dtype=int)
        n = self.num_qubits
        counts = {}
        for s in samples:
            key = format(int(s), f"0{n}b")
            counts[key] = counts.get(key, 0) + 1
        return Counts(counts)

    def sample_memory(self, shots=1024, seed=None):
        rng = np.random.default_rng(seed)
        probs = self.probabilities()
        samples = rng.choice(self._data.size, size=int(shots), p=probs) if probs.sum() > 0 else np.zeros(int(shots), dtype=int)
        n = self.num_qubits
        return [format(int(s), f"0{n}b") for s in samples]

    def measure(self, seed=None):
        rng = np.random.default_rng(seed)
        probs = self.probabilities()
        outcome = int(rng.choice(self._data.size, p=probs))
        arr = np.zeros_like(self._data)
        arr[outcome] = 1.0
        return Statevector(arr, dims=self._dims), outcome

    def evolve(self, other, qargs=None):
        if isinstance(other, QuantumCircuit):
            # Run the circuit starting from this statevector.
            from .._simulator import apply_matrix, _gate_indices, _instruction_qubits
            n = other.num_qubits
            if n != self.num_qubits:
                raise CircuitError("Circuit and statevector qubit counts do not match")
            state = self._data.copy()
            qidx = _gate_indices(other)
            for inst in other.data:
                op = inst.operation
                if op.name in ("measure", "reset", "barrier"):
                    continue
                if op.name == "mcx":
                    from .._simulator import _apply_op
                    state = _apply_op(state, op, _instruction_qubits(other, inst, qidx), n)
                else:
                    p = []
                    for x in op.params:
                        from ..circuit import Parameter, ParameterExpression
                        if isinstance(x, (Parameter, ParameterExpression)):
                            raise CircuitError("Circuit contains unbound parameters")
                        p.append(float(x))
                    mat = getattr(op, "_matrix", None)
                    if mat is None and op.name == "unitary":
                        raise CircuitError("Unitary gate has no matrix")
                    mat = _gate_matrix_ext(op.name, p, op.num_qubits, mat)
                    state = apply_matrix(state, _instruction_qubits(other, inst, qidx), mat, n)
            return Statevector(state, dims=self._dims)
        op = other
        if isinstance(op, Operator):
            mat = op.data
            k = op.num_qubits
            qargs = list(range(k)) if qargs is None else ([qargs] if isinstance(qargs, int) else list(qargs))
            if len(qargs) != k:
                raise CircuitError("Operator qubits do not match qargs")
            from .._simulator import apply_matrix
            return Statevector(apply_matrix(self._data, qargs, mat, self.num_qubits), dims=self._dims)
        if isinstance(op, (Gate, Instruction)):
            mat = op.to_matrix() if isinstance(op, Gate) else _gate_matrix_ext(op.name, op.params, op.num_qubits)
            k = int(round(math.log2(mat.shape[0])))
            qargs = list(range(k)) if qargs is None else ([qargs] if isinstance(qargs, int) else list(qargs))
            from .._simulator import apply_matrix
            return Statevector(apply_matrix(self._data, qargs, mat, self.num_qubits), dims=self._dims)
        raise CircuitError("Cannot evolve Statevector with this object")

    def expectation_value(self, oper, qargs=None):
        if not isinstance(oper, Operator):
            if isinstance(oper, (Gate, Instruction)):
                oper = Operator(oper)
            elif hasattr(oper, "to_matrix"):
                oper = Operator(oper.to_matrix())
            else:
                oper = Operator(oper)
        qargs = list(range(oper.num_qubits)) if qargs is None else ([qargs] if isinstance(qargs, int) else list(qargs))
        evolved = self.evolve(oper, qargs=qargs)
        return complex(np.vdot(self._data, evolved.data))


class Operator:
    """Dense matrix operator with common Qiskit Operator helpers."""

    def __init__(self, data, input_dims=None, output_dims=None):
        if isinstance(data, Operator):
            self._data = data.data.copy()
            self._input_dims = tuple(data._input_dims)
            self._output_dims = tuple(data._output_dims)
            return
        if isinstance(data, QuantumCircuit):
            from .._simulator import circuit_matrix
            arr = circuit_matrix(data)
            n = data.num_qubits
            in_dims = tuple([2] * n)
            out_dims = tuple([2] * n)
        elif isinstance(data, Gate):
            arr = data.to_matrix()
            k = int(round(math.log2(arr.shape[0])))
            in_dims = tuple([2] * k)
            out_dims = tuple([2] * k)
        elif isinstance(data, (Instruction,)):
            arr = _gate_matrix_ext(data.name, data.params, data.num_qubits)
            k = int(round(math.log2(arr.shape[0])))
            in_dims = tuple([2] * k)
            out_dims = tuple([2] * k)
        elif isinstance(data, str):
            arr = self._from_label_array(data)
            k = int(round(math.log2(arr.shape[0])))
            in_dims = tuple([2] * k)
            out_dims = tuple([2] * k)
        else:
            arr = np.asarray(data, dtype=complex)
            if arr.ndim == 1:
                n = int(round(math.log2(arr.size)))
                arr = arr.reshape(1 << n, 1 << n) if False else arr
            if arr.ndim != 2 or arr.shape[0] != arr.shape[1] or (arr.shape[0] & (arr.shape[0] - 1)) != 0:
                raise CircuitError("Operator data must be a square power-of-two matrix")
            n = int(round(math.log2(arr.shape[0])))
            in_dims = tuple([2] * n)
            out_dims = tuple([2] * n)
        if input_dims is not None:
            in_dims = tuple(int(d) for d in input_dims) if hasattr(input_dims, "__iter__") else (int(input_dims),)
        if output_dims is not None:
            out_dims = tuple(int(d) for d in output_dims) if hasattr(output_dims, "__iter__") else (int(output_dims),)
        self._data = arr.astype(complex, copy=True)
        self._input_dims = in_dims
        self._output_dims = out_dims

    @staticmethod
    def _from_label_array(label):
        mapping = {
            "I": np.eye(2, dtype=complex),
            "X": np.array([[0, 1], [1, 0]], dtype=complex),
            "Y": np.array([[0, -1j], [1j, 0]], dtype=complex),
            "Z": np.array([[1, 0], [0, -1]], dtype=complex),
            "H": np.array([[1, 1], [1, -1]], dtype=complex) / math.sqrt(2),
        }
        s = str(label).replace(" ", "")
        if not s:
            raise CircuitError("Empty operator label")
        out = np.array([[1.0 + 0j]])
        for ch in s:
            if ch not in mapping:
                raise CircuitError(f"Unsupported operator label character {ch!r}")
            out = np.kron(out, mapping[ch])
        return out

    @classmethod
    def from_label(cls, label):
        return cls(cls._from_label_array(label))

    @classmethod
    def from_circuit(cls, circuit):
        return cls(circuit)

    @property
    def data(self):
        return self._data

    @property
    def shape(self):
        return self._data.shape

    @property
    def num_qubits(self):
        return int(round(math.log2(self._data.shape[0])))

    def dims(self):
        return (self._output_dims, self._input_dims)

    def dim(self):
        return (self._output_dims, self._input_dims)

    def input_dims(self):
        return self._input_dims

    def output_dims(self):
        return self._output_dims

    def __len__(self):
        return self._data.shape[0]

    def __array__(self, dtype=None):
        return np.asarray(self._data, dtype=dtype) if dtype is not None else self._data.copy()

    def __matmul__(self, other):
        return Operator(self._data @ np.asarray(other, dtype=complex))

    def __mul__(self, other):
        if isinstance(other, (int, float, complex, np.number)):
            return Operator(self._data * other)
        return self.compose(other)

    def __rmul__(self, other):
        if isinstance(other, (int, float, complex, np.number)):
            return Operator(other * self._data)
        return NotImplemented

    def __add__(self, other):
        return Operator(self._data + np.asarray(other, dtype=complex))

    def __sub__(self, other):
        return Operator(self._data - np.asarray(other, dtype=complex))

    def __repr__(self):
        return "Operator(" + np.array2string(self._data, precision=6) + ")"

    def to_matrix(self):
        return self._data.copy()

    def compose(self, other, front=False):
        other = other if isinstance(other, Operator) else Operator(other)
        mat = other.data @ self._data if front else self._data @ other.data
        return Operator(mat)

    def dot(self, other):
        return self.compose(other)

    def tensor(self, other):
        other = other if isinstance(other, Operator) else Operator(other)
        return Operator(np.kron(self._data, other.data))

    def conjugate(self):
        return Operator(np.conj(self._data))

    def transpose(self):
        return Operator(self._data.T)

    def adjoint(self):
        return Operator(self._data.conj().T)

    def inverse(self):
        return Operator(np.linalg.inv(self._data))

    def is_unitary(self, atol=1e-8, rtol=1e-5):
        n = self.num_qubits
        eye = np.eye(1 << n, dtype=complex)
        return bool(np.allclose(self._data.conj().T @ self._data, eye, atol=atol, rtol=rtol))

    def evolve(self, state, qargs=None):
        if isinstance(state, Statevector):
            return Statevector(np.asarray(self._data @ state.data, dtype=complex))
        return np.asarray(self._data @ np.asarray(state, dtype=complex))

    def expectation_value(self, state):
        if isinstance(state, Statevector):
            return complex(np.vdot(state.data, self._data @ state.data))
        return complex(np.vdot(state, self._data @ state))


class DensityMatrix:
    """Dense density matrix with the common Qiskit helpers."""

    def __init__(self, data, dims=None):
        if isinstance(data, DensityMatrix):
            self._data = data.data.copy()
            self._dims = tuple(data._dims)
            return
        if isinstance(data, Statevector):
            vec = data.data
            self._data = np.outer(vec, vec.conj())
            self._dims = tuple(data.dims())
            return
        arr = np.asarray(data, dtype=complex)
        if arr.ndim != 2 or arr.shape[0] != arr.shape[1] or (arr.shape[0] & (arr.shape[0] - 1)) != 0:
            raise CircuitError("DensityMatrix data must be a square power-of-two matrix")
        self._data = arr.copy()
        n = int(round(math.log2(arr.shape[0])))
        self._dims = tuple([2] * n)

    @property
    def data(self):
        return self._data

    @property
    def shape(self):
        return self._data.shape

    @property
    def num_qubits(self):
        return int(round(math.log2(self._data.shape[0])))

    def dims(self):
        return self._dims

    def dim(self):
        return self._dims

    def __array__(self, dtype=None):
        return np.asarray(self._data, dtype=dtype) if dtype is not None else self._data.copy()

    def __repr__(self):
        return "DensityMatrix(" + np.array2string(self._data, precision=6) + ")"

    def trace(self):
        return complex(np.trace(self._data))

    def purity(self):
        return float(np.real(np.trace(self._data @ self._data)))

    def probabilities(self):
        probs = np.real(np.diag(self._data))
        probs = np.clip(probs, 0.0, None)
        total = float(probs.sum())
        return probs / total if total > 0 else probs

    def probabilities_dict(self):
        n = self.num_qubits
        return {format(i, f"0{n}b"): float(p) for i, p in enumerate(self.probabilities()) if p > 1e-15}

    def evolve(self, other, qargs=None):
        if isinstance(other, QuantumCircuit):
            from .._simulator import circuit_matrix
            u = circuit_matrix(other)
            return DensityMatrix(u @ self._data @ u.conj().T)
        if isinstance(other, (Gate, Instruction, Operator)):
            u = other.to_matrix() if isinstance(other, Gate) else (
                other.data if isinstance(other, Operator) else _gate_matrix_ext(other.name, other.params, other.num_qubits)
            )
            return DensityMatrix(u @ self._data @ u.conj().T)
        raise CircuitError("Cannot evolve DensityMatrix with this object")

    def expectation_value(self, oper, qargs=None):
        oper = oper if isinstance(oper, Operator) else Operator(oper)
        return complex(np.trace(self._data @ oper.data))

    def _repr_markdown_(self):
        probs = self.probabilities()
        n = max(self.num_qubits, 1)
        lines = ["| Basis state | Probability |", "| --- | ---: |"]
        for i, p in enumerate(probs):
            if p > 1e-12:
                lines.append(f"| `{format(i, f'0{n}b')}` | {p:.4f} |")
        return "\n".join(lines)


def state_fidelity(state1, state2):
    a = state1 if isinstance(state1, Statevector) else Statevector(state1)
    b = state2 if isinstance(state2, Statevector) else Statevector(state2)
    return float(abs(np.vdot(a.data, b.data)) ** 2)
