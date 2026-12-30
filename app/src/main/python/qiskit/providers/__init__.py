"""Minimal provider/backend/job interfaces for the bundled Qiskit compatibility layer."""

from __future__ import annotations

import enum
import uuid


class JobStatus(enum.Enum):
    INITIALIZING = "job is being initialized"
    QUEUED = "job is queued"
    VALIDATING = "job is being validated"
    RUNNING = "job is actively running"
    CANCELLED = "job has been cancelled"
    DONE = "job has successfully run"
    ERROR = "job incurred error"


class Options(dict):
    def __getattr__(self, key):
        try:
            return self[key]
        except KeyError as exc:
            raise AttributeError(key) from exc

    def __setattr__(self, key, value):
        self[key] = value


class Job:
    """Base job returning a Result from result()."""

    def __init__(self, result=None, job_id=None, status=JobStatus.DONE):
        self._result = result
        self._job_id = job_id or uuid.uuid4().hex
        self._status = status

    def job_id(self):
        return self._job_id

    def status(self):
        return self._status

    def result(self, timeout=None):
        return self._result

    def cancel(self):
        return False

    def done(self):
        return self._status in (JobStatus.DONE, JobStatus.CANCELLED, JobStatus.ERROR)


class JobV1(Job):
    pass


class Backend:
    """Minimal backend descriptor."""

    def __init__(self, name="aer_simulator", num_qubits=30):
        self._name = name
        self._num_qubits = int(num_qubits)

    def name(self):
        return self._name

    @property
    def num_qubits(self):
        return self._num_qubits

    def run(self, circuit, shots=1024, **kwargs):
        raise NotImplementedError


class BackendV1(Backend):
    pass


class BackendV2(Backend):
    pass
