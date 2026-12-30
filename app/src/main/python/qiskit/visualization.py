"""Lightweight visualization helpers for the bundled Qiskit-compatible layer."""

from __future__ import annotations

import io


def circuit_drawer(circuit, output=None, scale=0.7, filename=None, style=None,
                   interactive=False, plot_barriers=True, reverse_bits=False,
                   justify=None, vertical_compression="medium", idle_wires=True,
                   with_layout=True, fold=None, ax=None, initial_state=False,
                   cregbundle=None, **kwargs):
    """Draw a circuit as a readable text diagram (or write it to a file)."""
    n = circuit.num_qubits
    c = circuit.num_clbits
    lines = []
    if n == 0:
        lines.append("(empty circuit)")
    else:
        labels = [f"q{i}" for i in range(n)]
        if reverse_bits:
            labels = list(reversed(labels))
        lines.append("     " + " ".join(f"{l:>5}" for l in labels))
        for idx, inst in enumerate(circuit.data):
            op = inst.operation
            row = ["     "] + [" " * 6] * n
            for q in inst.qubits:
                qi = circuit.qubits.index(q)
                if reverse_bits:
                    qi = n - 1 - qi
                if op.name == "measure":
                    label = "M"
                elif op.name == "barrier":
                    label = "║"
                else:
                    label = op.name
                    if op.params:
                        try:
                            vals = ",".join(
                                f"{p:.2f}" if isinstance(p, (int, float)) else str(p) for p in op.params
                            )
                            label += f"({vals})"
                        except Exception:
                            label += "()"
                cell = f"{label:>5}─"
                row[qi + 1] = cell
            if op.num_qubits > 1 and op.name not in ("barrier", "measure"):
                qis = sorted((n - 1 - circuit.qubits.index(q) if reverse_bits else circuit.qubits.index(q)) for q in inst.qubits)
                for qi in range(qis[0] + 1, qis[-1]):
                    if row[qi + 1].strip() == "":
                        row[qi + 1] = "  │   "
            if op.name == "measure" and inst.clbits:
                ci = circuit.clbits.index(inst.clbits[0])
                lines.append("c" + str(ci) + " = " + "".join(row[1:]).rstrip())
            else:
                lines.append(" ".join(row).rstrip())
    text = "\n".join(lines)
    output = output or "text"
    if output == "text":
        if filename:
            with open(filename, "w", encoding="utf-8") as f:
                f.write(text + "\n")
        return text
    if output in ("mpl", "latex_source", "latex"):
        try:
            import matplotlib.pyplot as plt
            fig, ax = plt.subplots(figsize=(max(4, n * 1.2), max(2, len(circuit.data) * 0.35 + 1)))
            ax.axis("off")
            ax.text(0.01, 0.99, text, va="top", ha="left", family="monospace", fontsize=8)
            if filename:
                fig.savefig(filename, bbox_inches="tight")
            if ax is not None:
                plt.close(fig)
                return ax
            return fig
        except Exception:
            if filename:
                with open(filename, "w", encoding="utf-8") as f:
                    f.write(text + "\n")
            return text
    raise ValueError(f"Unsupported circuit drawer output {output!r}")


def plot_histogram(data, figsize=None, color=None, number_to_keep=None, sort="asc",
                   target_string=None, legend=None, title=None, ax=None,
                   filename=None, **kwargs):
    """Plot measurement counts or a list of count dictionaries with Matplotlib."""
    import matplotlib
    matplotlib.use("Agg", force=False)
    import matplotlib.pyplot as plt

    datasets = data if isinstance(data, list) else [data]
    labels_all = []
    for d in datasets:
        for k in (d.keys() if hasattr(d, "keys") else []):
            if k not in labels_all:
                labels_all.append(k)
    if number_to_keep is not None and len(labels_all) > int(number_to_keep):
        totals = {}
        for d in datasets:
            for k, v in d.items():
                totals[k] = totals.get(k, 0) + v
        labels_all = sorted(labels_all, key=lambda k: totals.get(k, 0), reverse=True)[:int(number_to_keep)]
    if sort == "desc":
        labels_all = sorted(labels_all, key=lambda k: sum(d.get(k, 0) for d in datasets), reverse=True)
    else:
        labels_all = sorted(labels_all, key=lambda k: (len(str(k)), str(k)))
    if ax is None:
        fig, ax = plt.subplots(figsize=figsize or (max(5, len(labels_all) * 0.55), 3.2))
    else:
        fig = ax.figure
    x = list(range(len(labels_all)))
    width = 0.8 / max(len(datasets), 1)
    for di, d in enumerate(datasets):
        values = [d.get(k, 0) for k in labels_all]
        ax.bar([i - 0.4 + width * (di + 0.5) for i in x], values, width=width,
               label=(legend[di] if isinstance(legend, (list, tuple)) and di < len(legend) else None))
    ax.set_xticks(x)
    ax.set_xticklabels([str(k) for k in labels_all], rotation=45 if len(labels_all) > 6 else 0, ha="right" if len(labels_all) > 6 else "center")
    ax.set_xlabel(target_string or "Measured bitstrings")
    ax.set_ylabel("Counts")
    if title:
        ax.set_title(title)
    if legend is not None:
        ax.legend()
    ax.grid(axis="y", alpha=0.25)
    fig.tight_layout()
    if filename:
        fig.savefig(filename, dpi=150, bbox_inches="tight")
    return fig


def plot_bloch_multivector(state, title=None, figsize=None, ax=None, **kwargs):
    import matplotlib
    matplotlib.use("Agg", force=False)
    import matplotlib.pyplot as plt
    from ..quantum_info import Statevector
    sv = state if isinstance(state, Statevector) else Statevector(state)
    n = max(sv.num_qubits, 1)
    if ax is None:
        fig, axes = plt.subplots(1, n, figsize=figsize or (3.0 * n, 3.0))
        axes = [axes] if n == 1 else list(axes)
    else:
        fig = ax.figure
        axes = [ax]
    probs = sv.probabilities()
    for q in range(sv.num_qubits):
        a = axes[q] if q < len(axes) else axes[-1]
        a.set_title(f"q{q}")
        a.set_xlim(-1.2, 1.2); a.set_ylim(-1.2, 1.2)
        a.set_aspect("equal")
        a.add_patch(plt.Circle((0, 0), 1.0, fill=False, color="#888888", lw=1))
        # Reduced Bloch vector via expectation values of X, Y, Z.
        from ..quantum_info import Operator
        try:
            ex = sv.expectation_value(Operator.from_label("I" * (sv.num_qubits - q - 1) + "X" + "I" * q)).real
            ey = sv.expectation_value(Operator.from_label("I" * (sv.num_qubits - q - 1) + "Y" + "I" * q)).real
            ez = sv.expectation_value(Operator.from_label("I" * (sv.num_qubits - q - 1) + "Z" + "I" * q)).real
            a.arrow(0, 0, ex, ey, head_width=0.08, color="#3b82f6")
            a.text(1.05, 0.0, f"Z={ez:+.2f}", fontsize=7)
        except Exception:
            pass
        a.axis("off")
    if title:
        fig.suptitle(title)
    fig.tight_layout()
    return fig
