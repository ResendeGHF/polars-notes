"""Pure-Python Qiskit-circuit compatibility layer.

Implements the common QuantumCircuit/QuantumRegister/ClassicalRegister API and the standard
gate set on top of NumPy. It is bundled read-only with Polars for offline teaching and
experimentation on Android, where upstream Qiskit's native/Rust wheels have no Android build.
"""

from __future__ import annotations

import copy
import math
import re

import numpy as np

from ..exception import CircuitError, QiskitError


class Qubit:
    __slots__ = ("register", "index")

    def __init__(self, register=None, index=None):
        self.register = register
        self.index = index

    def __hash__(self):
        return hash((self.register.name if self.register is not None else "", self.index))

    def __eq__(self, other):
        return isinstance(other, Qubit) and self.index == other.index and (
            self.register is other.register
            or (self.register is not None and other.register is not None and self.register.name == other.register.name)
        )

    def __repr__(self):
        if self.register is None:
            return f"Qubit({self.index})"
        return f"Qubit({self.register.name}[{self.index}])"


class Clbit:
    __slots__ = ("register", "index")

    def __init__(self, register=None, index=None):
        self.register = register
        self.index = index

    def __hash__(self):
        return hash((self.register.name if self.register is not None else "", self.index))

    def __eq__(self, other):
        return isinstance(other, Clbit) and self.index == other.index and (
            self.register is other.register
            or (self.register is not None and other.register is not None and self.register.name == other.register.name)
        )

    def __repr__(self):
        if self.register is None:
            return f"Clbit({self.index})"
        return f"Clbit({self.register.name}[{self.index}])"


class _Register:
    _bit_cls = Qubit
    _default_prefix = "q"

    def __init__(self, size, name=None, bits=None):
        size = int(size)
        if size < 0:
            raise CircuitError("Register size must be non-negative")
        self.name = str(name) if name else self._default_prefix
        self.size = size
        if bits is not None:
            self._bits = list(bits)
            self.size = len(self._bits)
        else:
            self._bits = [self._bit_cls(self, i) for i in range(size)]

    def __len__(self):
        return self.size

    def __iter__(self):
        return iter(self._bits)

    def __getitem__(self, key):
        if isinstance(key, slice):
            return self._bits[key]
        return self._bits[key]

    def __repr__(self):
        return f"{type(self).__name__}({self.size}, '{self.name}')"


class QuantumRegister(_Register):
    _bit_cls = Qubit
    _default_prefix = "q"


class ClassicalRegister(_Register):
    _bit_cls = Clbit
    _default_prefix = "c"


class AncillaRegister(QuantumRegister):
    _default_prefix = "a"


class Parameter:
    """A named symbolic real parameter usable in gate angles."""

    _next_id = 0

    def __init__(self, name, *, uuid=None):
        self.name = str(name)
        if uuid is None:
            uuid = f"p{Parameter._next_id}"
            Parameter._next_id += 1
        self._uuid = str(uuid)

    def __hash__(self):
        return hash((self.name, self._uuid))

    def __eq__(self, other):
        return isinstance(other, Parameter) and self._uuid == other._uuid

    def __repr__(self):
        return f"Parameter({self.name!r})"

    def _expr(self):
        return ParameterExpression(("param", self), frozenset((self,)))

    def __add__(self, other):
        return self._expr() + other

    def __radd__(self, other):
        return self._expr().__radd__(other)

    def __sub__(self, other):
        return self._expr() - other

    def __rsub__(self, other):
        return self._expr().__rsub__(other)

    def __mul__(self, other):
        return self._expr() * other

    def __rmul__(self, other):
        return self._expr().__rmul__(other)

    def __truediv__(self, other):
        return self._expr() / other

    def __rtruediv__(self, other):
        return self._expr().__rtruediv__(other)

    def __neg__(self):
        return self._expr().__neg__()

    def __pow__(self, other):
        return self._expr() ** other


class ParameterExpression:
    """Small expression tree supporting parameter arithmetic and assignment."""

    def __init__(self, node, params):
        self._node = node
        self._params = frozenset(params)

    @property
    def parameters(self):
        return set(self._params)

    def bind(self, values):
        def ev(node):
            op = node[0]
            if op == "num":
                return float(node[1])
            if op == "param":
                p = node[1]
                if p not in values:
                    raise CircuitError(f"Missing parameter value for {p.name}")
                return float(values[p])
            if op == "neg":
                return -ev(node[1])
            a = ev(node[1])
            b = ev(node[2])
            if op == "add":
                return a + b
            if op == "sub":
                return a - b
            if op == "mul":
                return a * b
            if op == "div":
                return a / b
            if op == "pow":
                return a ** b
            raise CircuitError(f"Unknown parameter operation {op}")
        return ev(self._node)

    def __float__(self):
        if self._params:
            raise CircuitError("Cannot convert an unbound ParameterExpression to float")
        return self.bind({})

    def _combine(self, op, other):
        if isinstance(other, ParameterExpression):
            other_expr = other
        elif isinstance(other, Parameter):
            other_expr = other._expr()
        elif isinstance(other, (int, float, np.number)):
            other_expr = ParameterExpression(("num", float(other)), frozenset())
        else:
            return NotImplemented
        return ParameterExpression((op, self._node, other_expr._node), self._params | other_expr._params)

    def __add__(self, other):
        return self._combine("add", other)

    def __radd__(self, other):
        if isinstance(other, (int, float, np.number)):
            return ParameterExpression(("add", ("num", float(other)), self._node), self._params)
        return NotImplemented

    def __sub__(self, other):
        return self._combine("sub", other)

    def __rsub__(self, other):
        if isinstance(other, (int, float, np.number)):
            return ParameterExpression(("sub", ("num", float(other)), self._node), self._params)
        return NotImplemented

    def __mul__(self, other):
        return self._combine("mul", other)

    def __rmul__(self, other):
        if isinstance(other, (int, float, np.number)):
            return ParameterExpression(("mul", ("num", float(other)), self._node), self._params)
        return NotImplemented

    def __truediv__(self, other):
        return self._combine("div", other)

    def __rtruediv__(self, other):
        if isinstance(other, (int, float, np.number)):
            return ParameterExpression(("div", ("num", float(other)), self._node), self._params)
        return NotImplemented

    def __pow__(self, other):
        return self._combine("pow", other)

    def __neg__(self):
        return ParameterExpression(("neg", self._node), self._params)

    def __repr__(self):
        return f"ParameterExpression({self._node!r})"


class ParameterVector:
    """A vector of named :class:`Parameter` objects."""

    def __init__(self, name, length=0):
        self.name = str(name)
        self._params = [Parameter(f"{self.name}[{i}]") for i in range(int(length))]

    def __len__(self):
        return len(self._params)

    def __iter__(self):
        return iter(self._params)

    def __getitem__(self, key):
        if isinstance(key, slice):
            return list(self._params[key])
        return self._params[key]

    def __repr__(self):
        return f"ParameterVector({self.name!r}, length={len(self._params)})"


def _resolve_params(params):
    out = []
    for p in params or ():
        if isinstance(p, ParameterExpression):
            out.append(p)
        elif isinstance(p, Parameter):
            out.append(p)
        else:
            out.append(float(p))
    return tuple(out)


class Instruction:
    def __init__(self, name, num_qubits=0, num_clbits=0, params=None, label=None, duration=None, unit="dt"):
        self.name = str(name)
        self.num_qubits = int(num_qubits)
        self.num_clbits = int(num_clbits)
        self.params = list(_resolve_params(params))
        self.label = label
        self.duration = duration
        self.unit = unit

    def copy(self, name=None):
        return Instruction(
            name or self.name, self.num_qubits, self.num_clbits, list(self.params),
            self.label, self.duration, self.unit,
        )

    def inverse(self):
        raise CircuitError(f"Inverse is not defined for instruction {self.name!r}")

    def __repr__(self):
        if self.params:
            return f"{type(self).__name__}({self.name!r}, {self.num_qubits}, params={self.params})"
        return f"{type(self).__name__}({self.name!r}, {self.num_qubits})"


class Gate(Instruction):
    def __init__(self, name, num_qubits, params=None, label=None, matrix=None):
        super().__init__(name, num_qubits, 0, params, label)
        self._matrix = np.asarray(matrix, dtype=complex) if matrix is not None else None

    def copy(self, name=None):
        return Gate(name or self.name, self.num_qubits, list(self.params), self.label, self._matrix)

    def to_matrix(self):
        if self._matrix is not None:
            arr = np.asarray(self._matrix, dtype=complex)
            if self.params:
                raise CircuitError("Parametrised custom gate needs resolved parameters")
            return arr
        from .._simulator import gate_matrix
        if any(isinstance(p, (Parameter, ParameterExpression)) for p in self.params):
            raise CircuitError("Cannot build a matrix of an unbound parameterised gate")
        return gate_matrix(self.name, self.params, self.num_qubits)

    def inverse(self):
        inv = {
            "s": "sdg", "sdg": "s", "t": "tdg", "tdg": "t",
            "sx": "sxdg", "sxdg": "sx",
        }.get(self.name)
        if inv:
            return Gate(inv, self.num_qubits)
        if self.name in ("i", "id", "x", "y", "z", "h", "cx", "cy", "cz", "ch", "swap", "ccx", "cswap"):
            return self.copy()
        if self.name == "rx" and len(self.params) == 1:
            return Gate("rx", 1, [-self.params[0]])
        if self.name == "ry" and len(self.params) == 1:
            return Gate("ry", 1, [-self.params[0]])
        if self.name == "rz" and len(self.params) == 1:
            return Gate("rz", 1, [-self.params[0]])
        if self.name in ("p", "u1") and len(self.params) == 1:
            return Gate(self.name, 1, [-self.params[0]])
        if self.name == "u" and len(self.params) == 3:
            return Gate("u", 1, [-self.params[2], -self.params[1], -self.params[0]])
        if self.name == "iswap":
            return Gate("iswap_dg", 2)
        if self._matrix is not None:
            return Gate(self.name, self.num_qubits, matrix=self._matrix.conj().T)
        raise CircuitError(f"Inverse is not defined for gate {self.name!r}")

    def control(self, num_ctrl_qubits=1, ctrl_state=None):
        n = int(num_ctrl_qubits)
        if ctrl_state not in (None, (1 << n) - 1):
            raise CircuitError("Open-controlled gates are not supported by the bundled simulator")
        if n == 1:
            ctrl_map = {
                "x": "cx", "y": "cy", "z": "cz", "h": "ch",
                "rx": "crx", "ry": "cry", "rz": "crz", "p": "cp", "u1": "cp",
            }
            mapped = ctrl_map.get(self.name)
            if mapped:
                return Gate(mapped, 1 + self.num_qubits, list(self.params))
        if self.name in ("x", "id", "i") and n == 2:
            return Gate("ccx", 3)
        raise CircuitError(f"Controlled {self.name!r} is not supported")


class Measure(Instruction):
    def __init__(self):
        super().__init__("measure", 1, 1)

    def copy(self, name=None):
        return Measure()


class Reset(Instruction):
    def __init__(self):
        super().__init__("reset", 1, 0)

    def copy(self, name=None):
        return Reset()


class Barrier(Instruction):
    def __init__(self, num_qubits=0, label=None):
        super().__init__("barrier", num_qubits, 0, label=label)

    def copy(self, name=None):
        return Barrier(self.num_qubits, self.label)


class CircuitInstruction:
    """One operation in a circuit: operation plus its qubit and clbit arguments."""

    __slots__ = ("operation", "qubits", "clbits")

    def __init__(self, operation, qubits=None, clbits=None):
        self.operation = operation
        self.qubits = tuple(qubits or ())
        self.clbits = tuple(clbits or ())

    def __iter__(self):
        yield self.operation
        yield self.qubits
        yield self.clbits

    def replace(self, operation=None, qubits=None, clbits=None):
        return CircuitInstruction(
            self.operation if operation is None else operation,
            self.qubits if qubits is None else qubits,
            self.clbits if clbits is None else clbits,
        )

    def __repr__(self):
        return f"CircuitInstruction({self.operation!r}, qubits={self.qubits!r}, clbits={self.clbits!r})"


class QuantumCircuit:
    """A quantum circuit with a NumPy statevector simulator-friendly gate set."""

    def __init__(self, *regs, name=None, global_phase=0.0, metadata=None):
        qregs = []
        cregs = []
        args = list(regs)
        if len(args) == 2 and all(isinstance(a, (int, np.integer)) for a in args):
            qregs.append(QuantumRegister(int(args[0]), "q"))
            cregs.append(ClassicalRegister(int(args[1]), "c"))
        elif len(args) == 1 and isinstance(args[0], (int, np.integer)):
            if int(args[0]) > 0:
                qregs.append(QuantumRegister(int(args[0]), "q"))
        elif len(args) >= 2 and isinstance(args[0], (list, tuple)) and isinstance(args[1], (list, tuple)) and not isinstance(args[0], _Register):
            # QuantumCircuit(qregs_list, cregs_list)
            for r in args[0]:
                (qregs if isinstance(r, QuantumRegister) else cregs).append(r)
            for r in args[1]:
                (qregs if isinstance(r, QuantumRegister) else cregs).append(r)
        else:
            for r in args:
                if isinstance(r, (list, tuple)):
                    for sub in r:
                        if isinstance(sub, QuantumRegister):
                            qregs.append(sub)
                        elif isinstance(sub, ClassicalRegister):
                            cregs.append(sub)
                elif isinstance(r, QuantumRegister):
                    qregs.append(r)
                elif isinstance(r, ClassicalRegister):
                    cregs.append(r)
                elif isinstance(r, (Qubit, Clbit)):
                    # Bare bits get collected into anonymous registers.
                    if isinstance(r, Qubit):
                        qregs.append(QuantumRegister(1, f"q{r.index}"))
                    else:
                        cregs.append(ClassicalRegister(1, f"c{r.index}"))
                else:
                    raise CircuitError(f"Unknown circuit argument: {r!r}")
        self.qregs = qregs
        self.cregs = cregs
        self._qubits = [b for r in qregs for b in r]
        self._clbits = [b for r in cregs for b in r]
        self.name = name
        self.global_phase = float(global_phase) if not isinstance(global_phase, (Parameter, ParameterExpression)) else global_phase
        self.metadata = dict(metadata or {})
        self._data = []
        self.calibrations = {}

    # --- basic geometry -------------------------------------------------
    @property
    def qubits(self):
        return list(self._qubits)

    @property
    def clbits(self):
        return list(self._clbits)

    @property
    def num_qubits(self):
        return len(self._qubits)

    @property
    def num_clbits(self):
        return len(self._clbits)

    @property
    def data(self):
        return self._data

    @data.setter
    def data(self, value):
        self._data = list(value)

    @property
    def parameters(self):
        found = []
        seen = set()
        def visit(p):
            if isinstance(p, Parameter):
                if p not in seen:
                    seen.add(p)
                    found.append(p)
            elif isinstance(p, ParameterExpression):
                for q in p.parameters:
                    if q not in seen:
                        seen.add(q)
                        found.append(q)
        for inst in self._data:
            for p in getattr(inst.operation, "params", ()):
                visit(p)
        visit(self.global_phase)
        return found

    @property
    def num_parameters(self):
        return len(self.parameters)

    def _resolve_qubit(self, bit):
        if isinstance(bit, Qubit):
            for i, b in enumerate(self._qubits):
                if b is bit:
                    return b
            for i, b in enumerate(self._qubits):
                if b == bit:
                    return b
            raise CircuitError(f"Qubit {bit!r} is not in the circuit")
        if isinstance(bit, (int, np.integer)):
            i = int(bit)
            if i < 0:
                i += len(self._qubits)
            if not 0 <= i < len(self._qubits):
                raise CircuitError(f"Qubit index {bit} out of range")
            return self._qubits[i]
        raise CircuitError(f"Expected a qubit or index, got {bit!r}")

    def _resolve_clbit(self, bit):
        if isinstance(bit, Clbit):
            for b in self._clbits:
                if b is bit:
                    return b
            for b in self._clbits:
                if b == bit:
                    return b
            raise CircuitError(f"Clbit {bit!r} is not in the circuit")
        if isinstance(bit, (int, np.integer)):
            i = int(bit)
            if i < 0:
                i += len(self._clbits)
            if not 0 <= i < len(self._clbits):
                raise CircuitError(f"Clbit index {bit} out of range")
            return self._clbits[i]
        raise CircuitError(f"Expected a clbit or index, got {bit!r}")

    def _bits_list(self, arg, is_clbit=False):
        cls = Clbit if is_clbit else Qubit
        resolve = self._resolve_clbit if is_clbit else self._resolve_qubit
        if isinstance(arg, cls):
            return [resolve(arg)]
        if isinstance(arg, (int, np.integer)):
            return [resolve(int(arg))]
        if isinstance(arg, _Register):
            if is_clbit and isinstance(arg, QuantumRegister):
                raise CircuitError("Expected a classical register")
            if not is_clbit and isinstance(arg, ClassicalRegister):
                raise CircuitError("Expected a quantum register")
            return [resolve(b) for b in arg]
        if hasattr(arg, "__iter__"):
            out = []
            for x in arg:
                out.extend(self._bits_list(x, is_clbit))
            return out
        raise CircuitError(f"Invalid bit argument {arg!r}")

    def _broadcast(self, args, is_clbits=False):
        lists = [self._bits_list(a, is_clbits) for a in args]
        if not lists:
            return []
        n = max(len(l) for l in lists)
        out = []
        for l in lists:
            if len(l) == n:
                out.append(l)
            elif len(l) == 1:
                out.append(l * n)
            else:
                raise CircuitError("Cannot broadcast register arguments of different lengths")
        return [tuple(x) for x in zip(*out)]

    def _append_instructions(self, op_factory, qargs, cargs=()):
        q_bits = [self._bits_list(a, False) for a in qargs]
        c_bits = [self._bits_list(a, True) for a in cargs]
        lists = q_bits + c_bits
        if not lists:
            return self
        n = max(len(l) for l in lists)
        for l in lists:
            if len(l) != n and len(l) != 1:
                raise CircuitError("Cannot broadcast arguments of different lengths")
        for i in range(n):
            qs = tuple((l[0] if len(l) == 1 else l[i]) for l in q_bits)
            cs = tuple((l[0] if len(l) == 1 else l[i]) for l in c_bits)
            op = op_factory(i) if callable(op_factory) else op_factory
            self._data.append(CircuitInstruction(op, qs, cs))
        return self

    # --- gate methods ---------------------------------------------------
    def _gate(self, name, qargs, params=()):
        qbits = [self._bits_list(q) for q in qargs]
        if not qbits:
            raise CircuitError(f"Gate {name} requires qubits")
        n = max(len(l) for l in qbits)
        for l in qbits:
            if len(l) != n and len(l) != 1:
                raise CircuitError("Cannot broadcast gate arguments of different lengths")
        for i in range(n):
            qs = tuple(l[0] if len(l) == 1 else l[i] for l in qbits)
            self._data.append(CircuitInstruction(Gate(name, len(qargs), params), qs, ()))
        return self

    def i(self, q): return self._gate("id", (q,))
    def id(self, q): return self._gate("id", (q,))
    def x(self, q): return self._gate("x", (q,))
    def y(self, q): return self._gate("y", (q,))
    def z(self, q): return self._gate("z", (q,))
    def h(self, q): return self._gate("h", (q,))
    def s(self, q): return self._gate("s", (q,))
    def sdg(self, q): return self._gate("sdg", (q,))
    def t(self, q): return self._gate("t", (q,))
    def tdg(self, q): return self._gate("tdg", (q,))
    def sx(self, q): return self._gate("sx", (q,))
    def sxdg(self, q): return self._gate("sxdg", (q,))

    def rx(self, theta, q): return self._gate("rx", (q,), (theta,))
    def ry(self, theta, q): return self._gate("ry", (q,), (theta,))
    def rz(self, phi, q): return self._gate("rz", (q,), (phi,))
    def p(self, phi, q): return self._gate("p", (q,), (phi,))
    def u(self, theta, phi, lam, q): return self._gate("u", (q,), (theta, phi, lam))
    def u1(self, lam, q): return self._gate("u1", (q,), (lam,))
    def u2(self, phi, lam, q): return self._gate("u2", (q,), (phi, lam))
    def u3(self, theta, phi, lam, q): return self._gate("u3", (q,), (theta, phi, lam))
    def phase(self, phi, q): return self.p(phi, q)

    def cx(self, control, target): return self._gate("cx", (control, target))
    def cnot(self, control, target): return self.cx(control, target)
    def cy(self, control, target): return self._gate("cy", (control, target))
    def cz(self, control, target): return self._gate("cz", (control, target))
    def ch(self, control, target): return self._gate("ch", (control, target))
    def crx(self, theta, control, target): return self._gate("crx", (control, target), (theta,))
    def cry(self, theta, control, target): return self._gate("cry", (control, target), (theta,))
    def crz(self, phi, control, target): return self._gate("crz", (control, target), (phi,))
    def cp(self, phi, control, target): return self._gate("cp", (control, target), (phi,))
    def cu(self, theta, phi, lam, gamma, control, target):
        return self._gate("cu", (control, target), (theta, phi, lam, gamma))
    def cu1(self, lam, control, target): return self.cp(lam, control, target)
    def cu3(self, theta, phi, lam, control, target): return self.cu(theta, phi, lam, 0.0, control, target)

    def swap(self, q1, q2): return self._gate("swap", (q1, q2))
    def iswap(self, q1, q2): return self._gate("iswap", (q1, q2))
    def rxx(self, theta, q1, q2): return self._gate("rxx", (q1, q2), (theta,))
    def ryy(self, theta, q1, q2): return self._gate("ryy", (q1, q2), (theta,))
    def rzz(self, theta, q1, q2): return self._gate("rzz", (q1, q2), (theta,))
    def rzx(self, theta, q1, q2): return self._gate("rzx", (q1, q2), (theta,))
    def ecr(self, q1, q2): return self._gate("ecr", (q1, q2))
    def dcx(self, q1, q2): return self._gate("dcx", (q1, q2))

    def ccx(self, c1, c2, target): return self._gate("ccx", (c1, c2, target))
    def toffoli(self, c1, c2, target): return self.ccx(c1, c2, target)
    def cswap(self, control, t1, t2): return self._gate("cswap", (control, t1, t2))

    def mcx(self, controls, target, ctrl_state=None):
        ctrl_bits = self._bits_list(controls)
        tbits = self._bits_list(target)
        if len(tbits) != 1:
            raise CircuitError("mcx expects a single target qubit")
        if ctrl_state not in (None, (1 << len(ctrl_bits)) - 1):
            raise CircuitError("Open-controlled mcx is not supported")
        if not ctrl_bits:
            return self.x(tbits[0])
        if len(ctrl_bits) == 1:
            return self.cx(ctrl_bits[0], tbits[0])
        if len(ctrl_bits) == 2:
            return self.ccx(ctrl_bits[0], ctrl_bits[1], tbits[0])
        self._data.append(CircuitInstruction(Gate("mcx", len(ctrl_bits) + 1), tuple(ctrl_bits + [tbits[0]]), ()))
        return self

    def mct(self, controls, target): return self.mcx(controls, target)

    def mcphase(self, phi, controls, target):
        ctrl_bits = self._bits_list(controls)
        tbits = self._bits_list(target)
        if len(tbits) != 1:
            raise CircuitError("mcphase expects a single target")
        self._data.append(CircuitInstruction(Gate("mcphase", len(ctrl_bits) + 1, (phi,)), tuple(ctrl_bits + [tbits[0]]), ()))
        return self

    def unitary(self, matrix, qubits, label=None):
        bits = self._bits_list(qubits)
        mat = np.asarray(matrix, dtype=complex)
        if mat.shape != (1 << len(bits), 1 << len(bits)):
            raise CircuitError("Unitary matrix size does not match qubits")
        self._data.append(CircuitInstruction(Gate("unitary", len(bits), matrix=mat, label=label), tuple(bits), ()))
        return self

    def barrier(self, *qargs):
        if qargs:
            bits = []
            for q in qargs:
                bits.extend(self._bits_list(q))
        else:
            bits = list(self._qubits)
        if bits:
            self._data.append(CircuitInstruction(Barrier(len(bits)), tuple(bits), ()))
        return self

    def reset(self, *qargs):
        if not qargs:
            qargs = (self._qubits,)
        for q in qargs:
            for b in self._bits_list(q):
                self._data.append(CircuitInstruction(Reset(), (b,), ()))
        return self

    def measure(self, qubit, cbit):
        qbits = self._bits_list(qubit)
        cbits = self._bits_list(cbit, True)
        if len(qbits) != len(cbits):
            if len(qbits) == 1:
                qbits = qbits * len(cbits)
            elif len(cbits) == 1:
                cbits = cbits * len(qbits)
            else:
                raise CircuitError("measure expects matching qubit and clbit counts")
        for q, c in zip(qbits, cbits):
            self._data.append(CircuitInstruction(Measure(), (q,), (c,)))
        return self

    def measure_all(self, add_bits=True):
        if add_bits or not self.cregs:
            name = "c"
            used = {r.name for r in self.cregs}
            if name in used:
                n = 1
                while f"c{n}" in used:
                    n += 1
                name = f"c{n}"
            creg = ClassicalRegister(self.num_qubits, name)
            self.cregs.append(creg)
            self._clbits.extend(creg._bits)
        if self.num_qubits == 0:
            return self
        self.barrier()
        cbits = self._clbits[-self.num_qubits:]
        for q, c in zip(self._qubits, cbits):
            self._data.append(CircuitInstruction(Measure(), (q,), (c,)))
        return self

    def measure_active(self, inplace=True):
        qc = self if inplace else self.copy()
        if not qc.cregs:
            creg = ClassicalRegister(qc.num_qubits, "c")
            qc.cregs.append(creg)
            qc._clbits.extend(creg._bits)
        for q, c in zip(qc._qubits, qc._clbits):
            qc._data.append(CircuitInstruction(Measure(), (q,), (c,)))
        return None if inplace else qc

    def append(self, instruction, qargs=None, cargs=None):
        if isinstance(instruction, QuantumCircuit):
            return self.compose(instruction, inplace=True, qubits=qargs, clbits=cargs)
        qargs = list(qargs or ())
        cargs = list(cargs or ())
        if not qargs and instruction.num_qubits:
            qargs = self._qubits[:instruction.num_qubits]
        if not cargs and instruction.num_clbits:
            cargs = self._clbits[:instruction.num_clbits]
        qbits = [self._resolve_qubit(q) for q in qargs]
        cbits = [self._resolve_clbit(c) for c in cargs]
        if len(qbits) != instruction.num_qubits:
            raise CircuitError(f"{instruction.name} expects {instruction.num_qubits} qubits, got {len(qbits)}")
        if len(cbits) != instruction.num_clbits:
            raise CircuitError(f"{instruction.name} expects {instruction.num_clbits} clbits, got {len(cbits)}")
        self._data.append(CircuitInstruction(instruction, tuple(qbits), tuple(cbits)))
        return self

    # --- composition/manipulation --------------------------------------
    def copy(self, name=None):
        new_qregs = [QuantumRegister(r.size, r.name) for r in self.qregs]
        new_cregs = [ClassicalRegister(r.size, r.name) for r in self.cregs]
        new = QuantumCircuit(*new_qregs, *new_cregs, name=name or self.name, global_phase=self.global_phase, metadata=dict(self.metadata))
        qmap = {id(old): newb for r_old, r_new in zip(self.qregs, new_qregs) for old, newb in zip(r_old, r_new)}
        cmap = {id(old): newb for r_old, r_new in zip(self.cregs, new_cregs) for old, newb in zip(r_old, r_new)}
        for inst in self._data:
            new._data.append(CircuitInstruction(
                inst.operation.copy(),
                tuple(qmap[id(q)] for q in inst.qubits),
                tuple(cmap[id(c)] for c in inst.clbits),
            ))
        return new

    def compose(self, other, inplace=False, front=False, qubits=None, clbits=None):
        target = self if inplace else self.copy()
        if not isinstance(other, QuantumCircuit):
            raise CircuitError("compose expects a QuantumCircuit")
        if qubits is None:
            qmap = {id(q): target._qubits[i] for i, q in enumerate(other._qubits) if i < target.num_qubits}
        else:
            qlist = target._bits_list(qubits)
            if len(qlist) != other.num_qubits:
                raise CircuitError("qubits mapping length does not match circuit")
            qmap = {id(q): qlist[i] for i, q in enumerate(other._qubits)}
        if clbits is None:
            cmap = {id(c): target._clbits[i] for i, c in enumerate(other._clbits) if i < target.num_clbits}
        else:
            clist = target._bits_list(clbits, True)
            if len(clist) != other.num_clbits:
                raise CircuitError("clbits mapping length does not match circuit")
            cmap = {id(c): clist[i] for i, c in enumerate(other._clbits)}
        new_insts = []
        for inst in other._data:
            if any(id(q) not in qmap for q in inst.qubits) or any(id(c) not in cmap for c in inst.clbits):
                raise CircuitError("Cannot compose circuit with unmapped bits")
            new_insts.append(CircuitInstruction(
                inst.operation.copy(),
                tuple(qmap[id(q)] for q in inst.qubits),
                tuple(cmap[id(c)] for c in inst.clbits),
            ))
        if front:
            target._data[0:0] = new_insts
        else:
            target._data.extend(new_insts)
        return target

    def inverse(self):
        inv = self.copy()
        out = []
        inverse_names = {"s": "sdg", "sdg": "s", "t": "tdg", "tdg": "t", "sx": "sxdg", "sxdg": "sx"}
        for inst in reversed(self._data):
            op = inst.operation
            if op.name in ("barrier",):
                continue
            if op.name in ("measure", "reset"):
                raise CircuitError(f"Cannot invert a circuit containing {op.name}")
            if op.name == "mcx":
                newop = Gate("mcx", op.num_qubits)
            elif op.name == "cswap":
                newop = Gate("cswap", op.num_qubits)
            elif op.name == "mcphase" and len(op.params) == 1:
                newop = Gate("mcphase", op.num_qubits, [-op.params[0]])
            elif isinstance(op, Gate):
                newop = op.inverse()
            else:
                raise CircuitError(f"Cannot invert {op.name}")
            out.append(CircuitInstruction(newop, inst.qubits, inst.clbits))
        inv._data = out
        if isinstance(inv.global_phase, (int, float)):
            inv.global_phase = -inv.global_phase
        return inv

    def assign_parameters(self, parameters, inplace=False, inplace_with_copy=False, **kwargs):
        if isinstance(parameters, dict):
            mapping = dict(parameters)
        elif isinstance(parameters, (list, tuple)):
            if isinstance(parameters[0], (list, tuple)) if parameters else False:
                mapping = {}
                for params, values in zip(self.parameters, parameters):
                    if isinstance(values, (list, tuple)) and not isinstance(values[0], (int, float, complex, np.number)):
                        mapping.update(params)
                    else:
                        mapping[params] = values
            else:
                if len(parameters) != len(self.parameters):
                    raise CircuitError("Parameter list length does not match circuit")
                mapping = dict(zip(self.parameters, parameters))
        else:
            mapping = {self.parameters[0]: parameters} if self.parameters else {}
        def resolve(p):
            if isinstance(p, Parameter):
                if p in mapping:
                    return float(mapping[p])
                return p
            if isinstance(p, ParameterExpression):
                if all(q in mapping for q in p.parameters):
                    return float(p.bind(mapping))
                return p
            return p
        target = self if inplace else self.copy()
        for inst in target._data:
            op = inst.operation
            if getattr(op, "params", None):
                op.params = [resolve(p) for p in op.params]
        target.global_phase = resolve(target.global_phase)
        return None if inplace else target

    def depth(self):
        if not self._data:
            return 0
        layers = {id(q): 0 for q in self._qubits}
        maxd = 0
        for inst in self._data:
            if inst.operation.name == "barrier":
                continue
            d = max((layers.get(id(q), 0) for q in inst.qubits), default=0) + 1
            for q in inst.qubits:
                layers[id(q)] = max(layers.get(id(q), 0), d)
            maxd = max(maxd, d)
        return maxd

    def count_ops(self):
        out = {}
        for inst in self._data:
            name = inst.operation.name
            out[name] = out.get(name, 0) + 1
        return out

    def size(self):
        return len(self._data)

    def width(self):
        return self.num_qubits + self.num_clbits

    def draw(self, output="text", **kwargs):
        from ..visualization import circuit_drawer
        return circuit_drawer(self, output=output, **kwargs)

    def _repr_markdown_(self):
        lines = ["```text", self.draw(output="text"), "```"]
        return "\n".join(lines)

    def qasm(self, formatted=False, filename=None):
        return to_qasm2(self, formatted=formatted, filename=filename)

    @classmethod
    def from_qasm_str(cls, qasm):
        return from_qasm2(qasm)

    def decompose(self, reps=1, **kwargs):
        return self.copy()


# ---------------------------------------------------------------------------
# Gate matrices

_I2 = np.eye(2, dtype=complex)
_X = np.array([[0, 1], [1, 0]], dtype=complex)
_Y = np.array([[0, -1j], [1j, 0]], dtype=complex)
_Z = np.array([[1, 0], [0, -1]], dtype=complex)
_H = np.array([[1, 1], [1, -1]], dtype=complex) / math.sqrt(2.0)
_S = np.array([[1, 0], [0, 1j]], dtype=complex)
_SDG = _S.conj().T
_T = np.array([[1, 0], [0, np.exp(1j * np.pi / 4)]], dtype=complex)
_TDG = _T.conj().T
_SX = 0.5 * np.array([[1 + 1j, 1 - 1j], [1 - 1j, 1 + 1j]], dtype=complex)
_SXDG = _SX.conj().T


def _u_matrix(theta, phi, lam):
    c = math.cos(theta / 2.0)
    s = math.sin(theta / 2.0)
    return np.array([
        [c, -np.exp(1j * lam) * s],
        [np.exp(1j * phi) * s, np.exp(1j * (phi + lam)) * c],
    ], dtype=complex)


def _controlled(u):
    u = np.asarray(u, dtype=complex)
    k = int(round(math.log2(u.shape[0])))
    dim = 1 << k
    m = np.zeros((dim * 2, dim * 2), dtype=complex)
    m[:dim, :dim] = np.eye(dim, dtype=complex)
    m[dim:, dim:] = u
    return m


def _rxx(theta):
    c = math.cos(theta / 2); s = -1j * math.sin(theta / 2)
    return np.array([
        [c, 0, 0, s], [0, c, s, 0], [0, s, c, 0], [s, 0, 0, c],
    ], dtype=complex)


def _ryy(theta):
    c = math.cos(theta / 2); s = 1j * math.sin(theta / 2)
    return np.array([
        [c, 0, 0, s], [0, c, -s, 0], [0, -s, c, 0], [s, 0, 0, c],
    ], dtype=complex)


def _rzz(theta):
    e = np.exp(-1j * theta / 2); f = np.exp(1j * theta / 2)
    return np.diag([e, f, f, e]).astype(complex)


def gate_matrix(name, params=(), num_qubits=None, matrix=None):
    if matrix is not None:
        return np.asarray(matrix, dtype=complex)
    p = [float(x) for x in (params or ())]
    if name in ("id", "i"):
        return _I2
    if name == "x":
        return _X
    if name == "y":
        return _Y
    if name == "z":
        return _Z
    if name == "h":
        return _H
    if name == "s":
        return _S
    if name == "sdg":
        return _SDG
    if name == "t":
        return _T
    if name == "tdg":
        return _TDG
    if name == "sx":
        return _SX
    if name == "sxdg":
        return _SXDG
    if name == "rx":
        c = math.cos(p[0] / 2); s = -1j * math.sin(p[0] / 2)
        return np.array([[c, s], [s, c]], dtype=complex)
    if name == "ry":
        c = math.cos(p[0] / 2); s = math.sin(p[0] / 2)
        return np.array([[c, -s], [s, c]], dtype=complex)
    if name == "rz":
        return np.array([[np.exp(-1j * p[0] / 2), 0], [0, np.exp(1j * p[0] / 2)]], dtype=complex)
    if name == "p" or name == "u1":
        return np.array([[1, 0], [0, np.exp(1j * p[0])]], dtype=complex)
    if name == "u2":
        return _u_matrix(math.pi / 2, p[0], p[1])
    if name in ("u", "u3"):
        return _u_matrix(p[0], p[1], p[2])
    if name in ("cx", "cnot", "cy", "cz", "ch"):
        base = {"cx": _X, "cnot": _X, "cy": _Y, "cz": _Z, "ch": _H}[name]
        return _controlled(base)
    if name == "crx":
        c = math.cos(p[0] / 2); s = -1j * math.sin(p[0] / 2)
        return _controlled(np.array([[c, s], [s, c]], dtype=complex))
    if name == "cry":
        c = math.cos(p[0] / 2); s = math.sin(p[0] / 2)
        return _controlled(np.array([[c, -s], [s, c]], dtype=complex))
    if name == "crz":
        return _controlled(np.array([[np.exp(-1j * p[0] / 2), 0], [0, np.exp(1j * p[0] / 2)]], dtype=complex))
    if name in ("cp", "cu1"):
        return _controlled(np.array([[1, 0], [0, np.exp(1j * p[0])]], dtype=complex))
    if name == "cu":
        theta, phi, lam, gamma = p[:4]
        u = _u_matrix(theta, phi, lam)
        c = np.zeros((4, 4), dtype=complex)
        c[0, 0] = 1
        c[1, 1] = np.exp(1j * gamma)
        c[2:, 2:] = np.exp(1j * gamma) * u
        return c
    if name == "cu3":
        return _controlled(_u_matrix(p[0], p[1], p[2]))
    if name == "swap":
        return np.array([[1, 0, 0, 0], [0, 0, 1, 0], [0, 1, 0, 0], [0, 0, 0, 1]], dtype=complex)
    if name == "iswap":
        return np.array([[1, 0, 0, 0], [0, 0, 1j, 0], [0, 1j, 0, 0], [0, 0, 0, 1]], dtype=complex)
    if name == "iswap_dg":
        return np.array([[1, 0, 0, 0], [0, 0, -1j, 0], [0, -1j, 0, 0], [0, 0, 0, 1]], dtype=complex)
    if name == "rxx":
        return _rxx(p[0])
    if name == "ryy":
        return _ryy(p[0])
    if name == "rzz":
        return _rzz(p[0])
    if name == "rzx":
        return _rzx_matrix(p[0])
    if name == "ccx" or name == "toffoli":
        m = np.eye(8, dtype=complex)
        m[6, 6] = 0; m[7, 7] = 0; m[6, 7] = 1; m[7, 6] = 1
        return m
    if name == "cswap":
        m = np.eye(8, dtype=complex)
        m[5, 5] = 0; m[5, 6] = 1; m[6, 6] = 0; m[6, 5] = 1
        return m
    if name == "ecr":
        # ECR = (X⊗I + Y⊗X?); implement the common Qiskit definition via H/CX decomposition matrix.
        m = np.array([
            [0, 0, 1, 1j], [0, 0, 1j, 1], [1, -1j, 0, 0], [-1j, 1, 0, 0],
        ], dtype=complex) / math.sqrt(2.0)
        return m
    if name == "dcx":
        # Double CNOT: CX(0,1) then CX(1,0)
        cx = _controlled(_X)
        cx_rev = np.array([[1, 0, 0, 0], [0, 0, 0, 1], [0, 0, 1, 0], [0, 1, 0, 0]], dtype=complex)
        return cx_rev @ cx
    if name == "unitary":
        if matrix is None:
            raise CircuitError("Unitary gate has no matrix")
        return np.asarray(matrix, dtype=complex)
    raise CircuitError(f"Unknown gate {name!r}")


def _rzx_matrix(theta):
    # exp(-i theta/2 Z⊗X)
    c = math.cos(theta / 2); s = -1j * math.sin(theta / 2)
    zx = np.array([
        [0, 0, 1, 0],
        [0, 0, 0, -1],
        [1, 0, 0, 0],
        [0, -1, 0, 0],
    ], dtype=complex)
    return c * np.eye(4, dtype=complex) + s * zx


# Patch rzx to the proper matrix without a self-referencing branch.
def _gate_matrix_ext(name, params, num_qubits=None, matrix=None):
    if name == "rzx":
        p = [float(x) for x in (params or ())]
        return _rzx_matrix(p[0])
    if name == "mcphase":
        p = [float(x) for x in (params or ())]
        k = int(num_qubits or 1)
        dim = 1 << k
        m = np.eye(dim, dtype=complex)
        m[dim - 1, dim - 1] = np.exp(1j * p[0])
        return m
    return gate_matrix(name, params, num_qubits, matrix)


# ---------------------------------------------------------------------------
# OpenQASM 2 (small, common subset)

def _qasm_expr(expr):
    if isinstance(expr, (int, float, np.number)):
        return repr(float(expr))
    if isinstance(expr, Parameter):
        return expr.name
    if isinstance(expr, ParameterExpression):
        return str(expr._node)
    return str(expr)


def to_qasm2(circuit, formatted=False, filename=None):
    lines = ["OPENQASM 2.0;", 'include "qelib1.inc";']
    for r in circuit.qregs:
        lines.append(f"qreg {r.name}[{r.size}];")
    for r in circuit.cregs:
        lines.append(f"creg {r.name}[{r.size}];")
    qpos = {id(q): (q.register.name, q.index) for q in circuit.qubits}
    cpos = {id(c): (c.register.name, c.index) for c in circuit.clbits}
    for inst in circuit.data:
        op = inst.operation
        qs = [f"{qpos[id(q)][0]}[{qpos[id(q)][1]}]" for q in inst.qubits]
        if op.name == "measure":
            c = inst.clbits[0]
            lines.append(f"measure {qs[0]} -> {cpos[id(c)][0]}[{cpos[id(c)][1]}];")
        elif op.name == "reset":
            lines.append(f"reset {qs[0]};")
        elif op.name == "barrier":
            lines.append(f"barrier {', '.join(qs)};")
        elif op.name == "unitary":
            raise CircuitError("QASM export of arbitrary unitary gates is not supported")
        else:
            name = "u3" if op.name == "u" else ("p" if op.name == "u1" else op.name)
            params = ""
            if op.params:
                params = "(" + ",".join(_qasm_expr(p) for p in op.params) + ")"
            lines.append(f"{name}{params} {', '.join(qs)};")
    text = "\n".join(lines) + "\n"
    if filename:
        with open(filename, "w", encoding="utf-8") as f:
            f.write(text)
    return text


def from_qasm2(text):
    if not isinstance(text, str):
        raise CircuitError("QASM input must be text")
    qregs = {}
    cregs = {}
    q_order = []
    c_order = []
    qc = None
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith("//"):
            continue
        for part in line.split(";"):
            part = part.strip()
            if not part or part.startswith("OPENQASM") or part.startswith("include"):
                continue
            m = re.match(r"^qreg\s+([A-Za-z_][A-Za-z0-9_]*)\s*\[\s*(\d+)\s*\]$", part)
            if m:
                r = QuantumRegister(int(m.group(2)), m.group(1))
                qregs[r.name] = r
                q_order.append(r)
                continue
            m = re.match(r"^creg\s+([A-Za-z_][A-Za-z0-9_]*)\s*\[\s*(\d+)\s*\]$", part)
            if m:
                r = ClassicalRegister(int(m.group(2)), m.group(1))
                cregs[r.name] = r
                c_order.append(r)
                continue
            if qc is None:
                qc = QuantumCircuit(*q_order, *c_order)
            def bit(tok, table):
                m = re.match(r"^([A-Za-z_][A-Za-z0-9_]*)\s*\[\s*(\d+)\s*\]$", tok.strip())
                if not m:
                    raise CircuitError(f"Invalid QASM bit reference {tok!r}")
                r = table.get(m.group(1))
                if r is None:
                    raise CircuitError(f"Unknown QASM register {m.group(1)!r}")
                return r[int(m.group(2))]
            m = re.match(r"^measure\s+(.+?)\s*->\s*(.+)$", part)
            if m:
                qc.measure(bit(m.group(1), qregs), bit(m.group(2), cregs))
                continue
            m = re.match(r"^reset\s+(.+)$", part)
            if m:
                qc.reset(bit(m.group(1), qregs))
                continue
            m = re.match(r"^barrier\s+(.+)$", part)
            if m:
                qc.barrier(*[bit(t, qregs) for t in m.group(1).split(",")])
                continue
            m = re.match(r"^([A-Za-z_][A-Za-z0-9_]*)(?:\s*\(([^)]*)\))?\s*(.*)$", part)
            if not m:
                raise CircuitError(f"Unsupported QASM statement: {part!r}")
            name, arg_text, bits_text = m.group(1), m.group(2), m.group(3)
            args = []
            if arg_text and arg_text.strip():
                args = [float(x.strip()) for x in arg_text.split(",") if x.strip()]
            bits = [bit(t, qregs) for t in bits_text.split(",") if t.strip()]
            method = getattr(qc, {"cnot": "cx", "toffoli": "ccx"}.get(name, name), None)
            if method is None:
                raise CircuitError(f"Unsupported QASM gate {name!r}")
            method(*args, *bits)
    if qc is None:
        qc = QuantumCircuit(*q_order, *c_order)
    return qc
