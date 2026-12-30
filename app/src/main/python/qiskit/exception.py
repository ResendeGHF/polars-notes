"""Exceptions for the bundled pure-Python Qiskit-compatible layer."""


class QiskitError(Exception):
    """Base error raised by Qiskit operations."""


class CircuitError(QiskitError):
    """Invalid circuit construction or operation."""


class QiskitBackendError(QiskitError):
    """Backend/simulator error."""


class MissingOptionalLibraryError(QiskitError):
    """An optional plotting/visualisation dependency is unavailable."""
