"""OpenQASM 2 loader/exporter subset."""

from ..circuit import from_qasm2 as loads, to_qasm2 as dumps

__all__ = ["loads", "dumps"]
