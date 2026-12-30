"""Result and counts helpers compatible with Qiskit."""

from __future__ import annotations

import copy


class Counts(dict):
    """Measurement counts with Qiskit's convenience helpers."""

    def most_frequent(self):
        if not self:
            return None
        return max(self, key=lambda k: self[k])

    def int_outcomes(self):
        return {int(k, 2): v for k, v in self.items()}

    def __repr__(self):
        return "Counts(" + ", ".join(f"{k!r}: {v}" for k, v in sorted(self.items(), key=lambda kv: (-kv[1], kv[0]))) + ")"

    def __str__(self):
        if not self:
            return "{}"
        return "\n".join(f"  {k}: {v}" for k, v in sorted(self.items(), key=lambda kv: (-kv[1], kv[0])))

    def _repr_markdown_(self):
        if not self:
            return "```text\n(no counts)\n```"
        rows = sorted(self.items(), key=lambda kv: (-kv[1], kv[0]))
        lines = ["| Outcome | Counts |", "| --- | ---: |"]
        lines.extend(f"| `{k}` | {v} |" for k, v in rows)
        return "\n".join(lines)


class ExperimentResultData:
    def __init__(self, **kwargs):
        for k, v in kwargs.items():
            setattr(self, k, v)

    def __getitem__(self, key):
        return getattr(self, key)

    def __contains__(self, key):
        return hasattr(self, key)

    def to_dict(self):
        return {k: v for k, v in self.__dict__.items() if not k.startswith("_")}


class ExperimentResult:
    def __init__(self, data=None, shots=1024, success=True, status="DONE", header=None, **metadata):
        self.data = data if data is not None else ExperimentResultData()
        if not isinstance(self.data, ExperimentResultData) and not hasattr(self.data, "__dict__"):
            self.data = ExperimentResultData(value=self.data)
        self.shots = shots
        self.success = success
        self.status = status
        self.header = dict(header or {})
        self.metadata = dict(metadata)

    def get_counts(self):
        if hasattr(self.data, "counts"):
            return self.data.counts
        return None

    def get_statevector(self, decimals=None):
        sv = getattr(self.data, "statevector", None)
        if sv is not None and decimals is not None:
            import numpy as np
            return np.round(sv, decimals)
        return sv

    def get_memory(self):
        return getattr(self.data, "memory", None)


class Result:
    """Container returned by simulator jobs, mirroring the common Qiskit Result API."""

    def __init__(self, results, backend_name="aer_simulator", backend_version="0.15.0", job_id=None,
                 qobj_id=None, success=True, status="COMPLETED", header=None, **metadata):
        self.results = list(results)
        self.backend_name = backend_name
        self.backend_version = backend_version
        self.job_id = job_id
        self.qobj_id = qobj_id
        self.success = success
        self.status = status
        self.header = header
        self.metadata = dict(metadata)

    def _select(self, experiment=None):
        if experiment is None:
            return self.results[0] if len(self.results) == 1 else self.results
        if isinstance(experiment, int):
            return self.results[experiment]
        if isinstance(experiment, str):
            for r in self.results:
                if getattr(r, "header", {}).get("name") == experiment:
                    return r
            try:
                return self.results[int(experiment)]
            except Exception:
                pass
        # Circuit object: find matching header name or fall back to index 0.
        name = getattr(experiment, "name", None)
        if name:
            for r in self.results:
                if getattr(r, "header", {}).get("name") == name:
                    return r
        return self.results[0]

    def get_counts(self, experiment=None):
        target = self._select(experiment)
        if isinstance(target, list):
            return [r.get_counts() for r in target]
        counts = target.get_counts()
        return Counts(counts or {})

    def get_statevector(self, experiment=None, decimals=None):
        target = self._select(experiment)
        if isinstance(target, list):
            return [r.get_statevector(decimals) for r in target]
        return target.get_statevector(decimals)

    def get_memory(self, experiment=None):
        target = self._select(experiment)
        if isinstance(target, list):
            return [r.get_memory() for r in target]
        return target.get_memory()

    def data(self, experiment=None):
        target = self._select(experiment)
        if isinstance(target, list):
            return [r.data.to_dict() if hasattr(r.data, "to_dict") else r.data for r in target]
        return target.data.to_dict() if hasattr(target.data, "to_dict") else target.data

    def get_quasi_dists(self, experiment=None):
        if experiment is None:
            return [self._quasi_dist(r.get_counts()) for r in self.results]
        target = self._select(experiment)
        return self._quasi_dist(target.get_counts())

    def _quasi_dist(self, counts):
        counts = counts or {}
        total = sum(counts.values())
        if total <= 0:
            return {}
        return {int(k, 2): v / total for k, v in counts.items()}

    def __repr__(self):
        return f"Result(backend_name={self.backend_name!r}, success={self.success}, results={len(self.results)})"

    def _repr_markdown_(self):
        if len(self.results) == 1:
            counts = self.results[0].get_counts()
            if counts:
                return "**Counts**\n\n" + counts._repr_markdown_()
            sv = self.results[0].get_statevector()
            if sv is not None:
                return sv._repr_markdown_() if hasattr(sv, "_repr_markdown_") else f"```text\n{sv}\n```"
        return f"```text\n{self!r}\n```"
