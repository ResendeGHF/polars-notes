"""Pure-NumPy statevector simulation for the bundled Qiskit-compatible layer."""

from __future__ import annotations

import math

import numpy as np

from .circuit import Parameter, ParameterExpression, _gate_matrix_ext, _I2
from .exception import CircuitError, QiskitError

MAX_QUBITS = 18


def _resolve_param(p):
    if isinstance(p, Parameter):
        raise CircuitError(f"Circuit parameter {p.name!r} is not bound")
    if isinstance(p, ParameterExpression):
        if p.parameters:
            raise CircuitError("Circuit contains unbound parameters")
        return float(p)
    return float(p)


def _resolve_op_params(op):
    return [_resolve_param(p) for p in getattr(op, "params", ())]


def _gate_matrix_for(op):
    p = _resolve_op_params(op)
    mat = getattr(op, "_matrix", None)
    if mat is None and op.name == "unitary":
        raise CircuitError("Unitary gate has no matrix")
    return _gate_matrix_ext(op.name, p, op.num_qubits, mat)


def apply_matrix(state, qargs, matrix, n):
    """Apply a 2^k x 2^k matrix to qubits [qargs] in little-endian state ordering."""
    k = len(qargs)
    if k == 0:
        return state
    mat = np.asarray(matrix, dtype=complex)
    if mat.shape != (1 << k, 1 << k):
        raise CircuitError("Gate matrix dimensions do not match target qubits")
    if k == 1:
        q = qargs[0]
        arr = state.reshape((2,) * n)
        ax = n - 1 - q
        moved = np.moveaxis(arr, ax, 0)
        new = np.tensordot(mat, moved, axes=([1], [0]))
        return np.moveaxis(new, 0, ax).reshape(-1)
    arr = state.reshape((2,) * n)
    axes = [n - 1 - q for q in qargs]
    other = [a for a in range(n) if a not in axes]
    perm = axes + other
    transposed = np.transpose(arr, perm)
    flat = transposed.reshape((1 << k, -1))
    updated = mat @ flat
    restored = updated.reshape((2,) * k + (2,) * len(other))
    inv_perm = np.argsort(perm)
    return np.transpose(restored, inv_perm).reshape(-1)


def _instruction_qubits(circuit, inst, qindex):
    return [qindex[id(q)] for q in inst.qubits]


def _apply_op(state, op, qindices, n):
    name = op.name
    if name in ("barrier", "measure", "reset"):
        return state
    if name == "mcx":
        controls = qindices[:-1]
        target = qindices[-1]
        dim = 1 << n
        idx = np.arange(dim)
        mask = np.zeros(dim, dtype=bool)
        # All controls must be 1; only pairs where target is 0 are swapped.
        ctrl_mask = 0
        for c in controls:
            ctrl_mask |= (1 << c)
        cond = (idx & ctrl_mask) == ctrl_mask
        tbit = 1 << target
        swap_idx = idx[cond & ((idx & tbit) == 0)]
        if swap_idx.size:
            partners = swap_idx | tbit
            tmp = state[swap_idx].copy()
            state[swap_idx] = state[partners]
            state[partners] = tmp
        return state
    mat = _gate_matrix_for(op)
    return apply_matrix(state, qindices, mat, n)


def _initial_state(n):
    state = np.zeros(1 << n, dtype=complex)
    state[0] = 1.0
    return state


def _gate_indices(circuit):
    return {id(q): i for i, q in enumerate(circuit.qubits)}


def _clbit_indices(circuit):
    return {id(c): i for i, c in enumerate(circuit.clbits)}


def _is_dynamic(circuit):
    """True when measurements/resets happen before the final measurement block."""
    seen_measure = False
    for inst in circuit.data:
        name = inst.operation.name
        if name == "barrier":
            continue
        if name == "measure":
            seen_measure = True
            continue
        if name == "reset":
            return True
        if seen_measure:
            return True
    return False


def statevector_for_circuit(circuit, initial_state=None):
    n = circuit.num_qubits
    if n > MAX_QUBITS:
        raise QiskitError(f"The bundled simulator supports at most {MAX_QUBITS} qubits (circuit has {n})")
    if initial_state is not None:
        state = np.asarray(initial_state, dtype=complex).reshape(-1).copy()
        if state.size != (1 << n):
            raise CircuitError("Initial state size does not match circuit qubits")
        norm = np.linalg.norm(state)
        if norm > 0:
            state /= norm
    else:
        state = _initial_state(n)
    qindex = _gate_indices(circuit)
    for inst in circuit.data:
        op = inst.operation
        if op.name in ("measure", "reset", "barrier"):
            continue
        state = _apply_op(state, op, _instruction_qubits(circuit, inst, qindex), n)
    phase = getattr(circuit, "global_phase", 0.0)
    if phase not in (0, 0.0) and not isinstance(phase, (Parameter, ParameterExpression)):
        state = state * np.exp(1j * float(phase))
    return state


def _collapse_measure(state, q, rng, force=None):
    n_state = state.size
    bit = 1 << q
    idx = np.arange(n_state)
    ones = (idx & bit) != 0
    p1 = float(np.sum(np.abs(state[ones]) ** 2))
    if not np.isfinite(p1):
        p1 = 0.0
    outcome = (1 if rng.random() < p1 else 0) if force is None else int(force)
    keep = ones if outcome else ~ones
    state = np.where(keep, state, 0)
    norm = np.linalg.norm(state)
    if norm > 0:
        state = state / norm
    else:
        state = _initial_state(0) if state.size == 1 else state
    return state, outcome


def _trajectory(circuit, rng):
    n = circuit.num_qubits
    state = _initial_state(n)
    qindex = _gate_indices(circuit)
    cindex = _clbit_indices(circuit)
    clbits = [0] * circuit.num_clbits
    for inst in circuit.data:
        op = inst.operation
        name = op.name
        qis = _instruction_qubits(circuit, inst, qindex)
        if name == "barrier":
            continue
        if name == "measure":
            q = qis[0]
            state, outcome = _collapse_measure(state, q, rng)
            if inst.clbits:
                clbits[cindex[id(inst.clbits[0])]] = outcome
            continue
        if name == "reset":
            q = qis[0]
            state, outcome = _collapse_measure(state, q, rng)
            if outcome:
                state = apply_matrix(state, [q], _I2 if False else _gate_matrix_ext("x", [], 1), n)
            continue
        state = _apply_op(state, op, qis, n)
    return state, clbits


def simulate(circuit, shots=1024, seed_simulator=None, memory=False, initial_state=None):
    """Run [circuit] and return a dict with counts/memory/statevector (NumPy arrays)."""
    n = circuit.num_qubits
    if n > MAX_QUBITS:
        raise QiskitError(f"The bundled simulator supports at most {MAX_QUBITS} qubits (circuit has {n})")
    shots = int(shots if shots is not None else 1024)
    if shots < 1 or shots > 1_000_000:
        raise QiskitError("shots must be between 1 and 1,000,000")
    rng = np.random.default_rng(seed_simulator)
    dynamic = _is_dynamic(circuit)
    state = statevector_for_circuit(circuit, initial_state=initial_state)
    measurements = []
    for inst in circuit.data:
        if inst.operation.name == "measure":
            measurements.append((id(inst.qubits[0]), id(inst.clbits[0]) if inst.clbits else None))
    qindex = _gate_indices(circuit)
    cindex = _clbit_indices(circuit)
    counts = {}
    mem = []
    if dynamic:
        for _ in range(shots):
            _, clbits = _trajectory(circuit, rng)
            bits = 0
            for i, b in enumerate(clbits):
                if b:
                    bits |= (1 << i)
            width = max(circuit.num_clbits, 1)
            key = format(bits, f"0{width}b") if circuit.num_clbits else format(bits, f"0{n}b")
            counts[key] = counts.get(key, 0) + 1
            if memory:
                mem.append(key)
        out = {"counts": counts}
        if memory:
            out["memory"] = mem
        return out
    probs = np.abs(state) ** 2
    total = float(probs.sum())
    if total > 0:
        probs = probs / total
    if circuit.num_clbits > 0 and measurements:
        samples = rng.choice(state.size, size=shots, p=probs) if probs.sum() > 0 else np.zeros(shots, dtype=int)
        meas_q = [qindex[qid] for qid, _ in measurements]
        meas_c = [cindex[cid] if cid is not None else -1 for _, cid in measurements]
        for s in samples:
            s = int(s)
            bits = 0
            for q, c in zip(meas_q, meas_c):
                if c >= 0 and ((s >> q) & 1):
                    bits |= (1 << c)
            key = format(bits, f"0{circuit.num_clbits}b")
            counts[key] = counts.get(key, 0) + 1
            if memory:
                mem.append(key)
        out = {"counts": counts}
        if memory:
            out["memory"] = mem
        return out
    # No measurements: sample all qubits for counts and also expose the statevector.
    if shots > 0:
        samples = rng.choice(state.size, size=shots, p=probs) if probs.sum() > 0 else np.zeros(shots, dtype=int)
        width = max(n, 1)
        for s in samples:
            key = format(int(s), f"0{width}b")
            counts[key] = counts.get(key, 0) + 1
            if memory:
                mem.append(key)
    out = {"counts": counts, "statevector": state.copy()}
    if memory:
        out["memory"] = mem
    return out


def circuit_matrix(circuit):
    n = circuit.num_qubits
    if n > 12:
        raise CircuitError("Operator from a circuit is limited to 12 qubits")
    if any(inst.operation.name in ("measure", "reset") for inst in circuit.data):
        raise CircuitError("Cannot build an operator from a circuit with measure/reset")
    dim = 1 << n
    out = np.zeros((dim, dim), dtype=complex)
    qindex = _gate_indices(circuit)
    for col in range(dim):
        state = np.zeros(dim, dtype=complex)
        state[col] = 1.0
        for inst in circuit.data:
            op = inst.operation
            if op.name == "barrier":
                continue
            state = _apply_op(state, op, _instruction_qubits(circuit, inst, qindex), n)
        out[:, col] = state
    return out
