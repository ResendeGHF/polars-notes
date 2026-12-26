"""A lightweight, pure-Python Polars-compatible DataFrame layer.

Polars' native extension is not available as an Android/arm64 wheel, so Polars Notes
ships this dependency-free compatibility layer.  It implements the everyday DataFrame,
Series, expression and CSV/JSON I/O surface used in notebook cells while preserving the
``import polars as pl`` workflow and the same result protocol as native Polars.
"""

from __future__ import annotations

import csv
import json as _json
import math
import statistics

__version__ = "xnotes-polars-compat-1"


class PolarsError(Exception):
    pass


class _Expr:
    def __init__(self, fn=None, name=None, root=None, children=(), aggregate=False):
        self._fn = fn
        self._name = name
        self._root = root if root is not None else self
        self._children = children
        self._aggregate = aggregate

    def _eval(self, frame, row=None, col=None, index=0):
        if self._fn is not None:
            return self._fn(frame, row, col, index)
        if row is not None:
            name = self._name
            if name not in frame.columns:
                raise PolarsError(f"Column '{name}' not found")
            value = row.get(name)
        else:
            name = self._name
            if name not in frame._columns:
                raise PolarsError(f"Column '{name}' not found")
            values = frame._columns[name]
            value = values[index] if 0 <= index < len(values) else None
        return value

    def _label(self):
        if self._name is not None:
            return self._name
        if self._root is not self and self._root._label() != "literal":
            return self._root._label()
        return "literal"

    def alias(self, name):
        return _Expr(fn=self._eval, name=str(name), root=self)

    def _bin(self, other, op, label):
        if not isinstance(other, _Expr):
            other = lit(other)
        left, right = self, other
        return _Expr(fn=lambda f, r, c, i: op(left._eval(f, r, c, i), right._eval(f, r, c, i)), name=label, root=self._root)

    def __add__(self, other): return self._bin(other, lambda a, b: a + b, f"{self._label()}+{getattr(other, '_label', lambda: other)()}".replace(" ", ""))
    def __radd__(self, other): return lit(other)._bin(self, lambda a, b: a + b, self._label())
    def __sub__(self, other): return self._bin(other, lambda a, b: a - b, f"{self._label()}-{getattr(other, '_label', lambda: other)()}".replace(" ", ""))
    def __rsub__(self, other): return lit(other)._bin(self, lambda a, b: a - b, self._label())
    def __mul__(self, other): return self._bin(other, lambda a, b: a * b, f"{self._label()}*{getattr(other, '_label', lambda: other)()}".replace(" ", ""))
    def __rmul__(self, other): return lit(other)._bin(self, lambda a, b: a * b, self._label())
    def __truediv__(self, other): return self._bin(other, lambda a, b: a / b if b not in (0, None) else None, f"{self._label()}/{getattr(other, '_label', lambda: other)()}".replace(" ", ""))
    def __rtruediv__(self, other): return lit(other)._bin(self, lambda a, b: a / b if b not in (0, None) else None, self._label())
    def __floordiv__(self, other): return self._bin(other, lambda a, b: a // b if b not in (0, None) else None, f"{self._label()}//{getattr(other, '_label', lambda: other)()}".replace(" ", ""))
    def __mod__(self, other): return self._bin(other, lambda a, b: a % b if b not in (0, None) else None, self._label())
    def __pow__(self, other): return self._bin(other, lambda a, b: a ** b if a is not None and b is not None else None, f"{self._label()}**{getattr(other, '_label', lambda: other)()}".replace(" ", ""))
    def __neg__(self): return _Expr(fn=lambda f, r, c, i: -self._eval(f, r, c, i), name=self._label(), root=self._root)
    def __eq__(self, other): return self._bin(other, lambda a, b: a == b, self._label())
    def __ne__(self, other): return self._bin(other, lambda a, b: a != b, self._label())
    def __lt__(self, other): return self._bin(other, lambda a, b: a is not None and b is not None and a < b, self._label())
    def __le__(self, other): return self._bin(other, lambda a, b: a is not None and b is not None and a <= b, self._label())
    def __gt__(self, other): return self._bin(other, lambda a, b: a is not None and b is not None and a > b, self._label())
    def __ge__(self, other): return self._bin(other, lambda a, b: a is not None and b is not None and a >= b, self._label())
    def __and__(self, other): return self._bin(other, lambda a, b: bool(a) and bool(b), self._label())
    def __or__(self, other): return self._bin(other, lambda a, b: bool(a) or bool(b), self._label())
    def __invert__(self): return _Expr(fn=lambda f, r, c, i: not bool(self._eval(f, r, c, i)), name=self._label(), root=self._root)

    def is_null(self): return _Expr(fn=lambda f, r, c, i: self._eval(f, r, c, i) is None, name=self._label(), root=self._root)
    def is_not_null(self): return _Expr(fn=lambda f, r, c, i: self._eval(f, r, c, i) is not None, name=self._label(), root=self._root)
    def fill_null(self, value): return _Expr(fn=lambda f, r, c, i: value if self._eval(f, r, c, i) is None else self._eval(f, r, c, i), name=self._label(), root=self._root)
    def is_in(self, values):
        vals = set(values)
        return _Expr(fn=lambda f, r, c, i: self._eval(f, r, c, i) in vals, name=self._label(), root=self._root)

    def _agg(self, fn, name):
        return _Expr(fn=lambda f, r, c, i: fn([self._eval(f, None, c, k) for k in range(f.height)]), name=name, root=self._root, aggregate=True)

    def sum(self): return self._agg(lambda xs: sum(x for x in xs if x is not None), f"{self._label()}_sum")
    def mean(self): return self._agg(lambda xs: (sum(x for x in xs if x is not None) / len([x for x in xs if x is not None])) if any(x is not None for x in xs) else None, self._label())
    def min(self): return self._agg(lambda xs: min((x for x in xs if x is not None), default=None), self._label())
    def max(self): return self._agg(lambda xs: max((x for x in xs if x is not None), default=None), self._label())
    def count(self): return self._agg(lambda xs: len([x for x in xs if x is not None]), f"{self._label()}_count")
    def first(self): return self._agg(lambda xs: xs[0] if xs else None, self._label())
    def last(self): return self._agg(lambda xs: xs[-1] if xs else None, self._label())
    def len(self): return self._agg(lambda xs: len(xs), "len")
    def n_unique(self): return self._agg(lambda xs: len(set(x for x in xs if x is not None)), f"{self._label()}_n_unique")

    def _str_call(self, name, fn):
        def apply(value):
            if value is None:
                return None
            return fn(str(value))
        return _Expr(fn=lambda f, r, c, i: apply(self._eval(f, r, c, i)), name=name, root=self._root)

    @property
    def str(self):
        outer = self

        class _Str:
            def contains(self, pattern, literal=False):
                return outer._str_call(outer._label(), lambda s: (str(pattern) in s) if literal else _contains(s, str(pattern), False))
            def starts_with(self, prefix): return outer._str_call(outer._label(), lambda s: s.startswith(str(prefix)))
            def ends_with(self, suffix): return outer._str_call(outer._label(), lambda s: s.endswith(str(suffix)))
            def to_lowercase(self): return outer._str_call(outer._label(), lambda s: s.lower())
            def to_uppercase(self): return outer._str_call(outer._label(), lambda s: s.upper())
            def strip_chars(self): return outer._str_call(outer._label(), lambda s: s.strip())
            def replace(self, old, new, literal=False): return outer._str_call(outer._label(), lambda s: s.replace(str(old), str(new)))
        return _Str()

    def __getattr__(self, item):
        if item.startswith("_"):
            raise AttributeError(item)
        outer = self

        class _Namespaced:
            def __call__(self, *args, **kwargs):
                return _Expr(fn=lambda f, r, c, i: _apply_method(outer._eval(f, r, c, i), item, args), name=outer._label(), root=outer._root)
        return _Namespaced()


def _contains(s, pattern, literal):
    if literal:
        return pattern in s
    import re
    return re.search(pattern, s) is not None


def _apply_method(value, name, args):
    if value is None:
        return None
    if name == "round":
        return round(value, *(args or (0,)))
    if name == "abs":
        return abs(value)
    if name == "sqrt":
        return math.sqrt(value)
    if name == "log":
        return math.log(value)
    if name == "exp":
        return math.exp(value)
    method = getattr(value, name, None)
    if callable(method):
        return method(*args)
    raise PolarsError(f"Unsupported expression method: {name}")


def col(name):
    return _Expr(name=str(name))


def lit(value):
    return _Expr(fn=lambda f, r, c, i: value, name="literal")


def _expr_unary(expr, fn, name=None):
    return _Expr(fn=lambda f, r, c, i: fn(expr._eval(f, r, c, i)), name=name or expr._label(), root=expr._root)


def _apply_unary(fn):
    def apply(expr):
        if isinstance(expr, _Expr):
            return _expr_unary(expr, fn)
        try:
            return fn(expr)
        except Exception:
            return fn(expr)
    return apply


def _pl_sum(expr):
    return expr.sum() if isinstance(expr, _Expr) else sum(expr)


def _pl_mean(expr):
    return expr.mean() if isinstance(expr, _Expr) else (sum(expr) / len(expr) if expr else None)


def _pl_min(expr):
    return expr.min() if isinstance(expr, _Expr) else min(expr)


def _pl_max(expr):
    return expr.max() if isinstance(expr, _Expr) else max(expr)


def _pl_count(expr=None):
    return expr.count() if isinstance(expr, _Expr) else (expr if expr is not None else _builtin_count)


def _pl_first(expr):
    return expr.first() if isinstance(expr, _Expr) else (expr[0] if expr else None)


def _pl_last(expr):
    return expr.last() if isinstance(expr, _Expr) else (expr[-1] if expr else None)


def _pl_len(expr=None):
    return expr.len() if isinstance(expr, _Expr) else len(expr)


def _pl_abs(expr):
    if isinstance(expr, _Expr):
        return _expr_unary(expr, lambda v: None if v is None else abs(v))
    return abs(expr)


def _pl_sqrt(expr):
    return _expr_unary(expr, lambda v: None if v is None else math.sqrt(v))


def _pl_exp(expr):
    return _expr_unary(expr, lambda v: None if v is None else math.exp(v))


def _pl_log(expr):
    return _expr_unary(expr, lambda v: None if v in (None, 0) else math.log(v))


def _pl_format(expr, fmt_string):
    return _Expr(fn=lambda f, r, c, i: fmt_string.replace("{}", str(expr._eval(f, r, c, i))), name=expr._label(), root=expr._root)


import builtins as _builtins
_builtin_count = _builtins.len

_PUBLIC_FUNCS = {
    "sum": _pl_sum,
    "mean": _pl_mean,
    "min": _pl_min,
    "max": _pl_max,
    "count": _pl_count,
    "first": _pl_first,
    "last": _pl_last,
    "len": _pl_len,
    "abs": _pl_abs,
    "sqrt": _pl_sqrt,
    "exp": _pl_exp,
    "log": _pl_log,
    "format": _pl_format,
}


def __getattr__(name):
    if name in _PUBLIC_FUNCS:
        return _PUBLIC_FUNCS[name]
    raise AttributeError(name)




class _When:
    def __init__(self, predicate):
        self.predicate = predicate if isinstance(predicate, _Expr) else lit(predicate)
        self._cases = []
        self._otherwise = None

    def then(self, value):
        self._cases.append((self.predicate, value if isinstance(value, _Expr) else lit(value)))
        return self

    def when(self, predicate):
        self._cases.append((self.predicate, None))
        self._cases[-1] = (self._cases[-1][0], _When(predicate))
        return self

    def otherwise(self, value):
        self._otherwise = value if isinstance(value, _Expr) else lit(value)
        return self._build()

    def _build(self):
        cases = list(self._cases)
        other = self._otherwise or lit(None)
        def evaluate(f, r, c, i):
            for pred, val in cases:
                if isinstance(val, _When):
                    val = val.otherwise(other)
                if bool(pred._eval(f, r, c, i)):
                    return val._eval(f, r, c, i)
            return other._eval(f, r, c, i)
        return _Expr(fn=evaluate, name="when", root=self)


def when(predicate):
    return _When(predicate)


class Series:
    def __init__(self, values=None, name="", dtype=None):
        self.name = str(name or "")
        self._values = list(values or [])
        self.dtype = dtype or _infer_dtype(self._values)

    @property
    def shape(self):
        return (len(self._values),)

    def __len__(self):
        return len(self._values)

    def to_list(self):
        return list(self._values)

    def head(self, n=10):
        return Series(self._values[:n], self.name, self.dtype)

    def tail(self, n=10):
        return Series(self._values[-n:], self.name, self.dtype)

    def sum(self):
        return sum(v for v in self._values if isinstance(v, (int, float)) and not isinstance(v, bool))

    def mean(self):
        nums = [v for v in self._values if isinstance(v, (int, float)) and not isinstance(v, bool)]
        return sum(nums) / len(nums) if nums else None

    def min(self):
        vals = [v for v in self._values if v is not None]
        return min(vals) if vals else None

    def max(self):
        vals = [v for v in self._values if v is not None]
        return max(vals) if vals else None

    def sort(self, descending=False):
        return Series(sorted(self._values, key=lambda v: (v is None, v), reverse=descending), self.name, self.dtype)

    def __iter__(self):
        return iter(self._values)

    def __getitem__(self, item):
        if isinstance(item, slice):
            return Series(self._values[item], self.name, self.dtype)
        return self._values[item]

    def __eq__(self, other):
        if isinstance(other, Series):
            other = other._values
        if isinstance(other, (list, tuple)):
            return Series([a == b for a, b in zip(self._values, other)], self.name, "Boolean")
        return Series([a == other for a in self._values], self.name, "Boolean")

    def __repr__(self):
        return f"Series[{len(self._values)}] {self.name!r} {self.dtype}\n" + "\n".join(str(v) for v in self._values[:10])


def _infer_dtype(values):
    non_null = [v for v in values if v is not None]
    if not non_null:
        return "Null"
    if all(isinstance(v, bool) for v in non_null):
        return "Boolean"
    if all(isinstance(v, int) and not isinstance(v, bool) for v in non_null):
        return "Int64"
    if all(isinstance(v, (int, float)) and not isinstance(v, bool) for v in non_null):
        return "Float64"
    if all(isinstance(v, str) for v in non_null):
        return "String"
    return "Object"


class _GroupBy:
    def __init__(self, frame, by):
        self.frame = frame
        self.by = [by] if isinstance(by, str) else list(by)

    def agg(self, *exprs):
        groups = {}
        order = []
        for i, row in enumerate(self.frame._rows()):
            key = tuple(row.get(c) for c in self.by)
            if key not in groups:
                groups[key] = []
                order.append(key)
            groups[key].append((i, row))
        data = {c: [k[j] for k in order] for j, c in enumerate(self.by)}
        for expr in exprs:
            if not isinstance(expr, _Expr):
                expr = lit(expr)
            label = expr._label()
            # Aggregating expressions carry the inner column name via _root.
            values = []
            for key in order:
                rows = groups[key]
                sub = DataFrame({c: [dict_row.get(c) for _, dict_row in rows] for c in self.frame.columns})
                if not rows:
                    values.append(None)
                    continue
                if expr._fn is not None:
                    try:
                        values.append(expr._eval(sub, None, 0, 0))
                        continue
                    except Exception:
                        pass
                col_name = expr._root._label()
                raw = [dict_row.get(col_name) for _, dict_row in rows]
                values.append(raw[0] if raw else None)
            if label in data:
                label = f"{label}_agg"
            data[label] = values
        return DataFrame(data)


class DataFrame:
    def __init__(self, data=None, schema=None, columns=None, orient=None):
        self._columns = {}
        if data is None:
            data = {}
        if isinstance(data, DataFrame):
            self._columns = {c: list(v) for c, v in data._columns.items()}
        elif isinstance(data, dict):
            names = list(data.keys())
            if columns is not None:
                names = list(columns)
            for name in names:
                vals = data.get(name, [])
                if isinstance(vals, Series):
                    vals = vals.to_list()
                elif not isinstance(vals, (list, tuple)):
                    vals = [vals] if not hasattr(vals, "__iter__") else list(vals)
                self._columns[str(name)] = list(vals)
        elif isinstance(data, (list, tuple)):
            rows = list(data)
            if not rows:
                names = list(columns or [])
                for n in names:
                    self._columns[str(n)] = []
            elif isinstance(rows[0], dict):
                names = list(columns or [])
                if not names:
                    for r in rows:
                        for k in r.keys():
                            if str(k) not in names:
                                names.append(str(k))
                for n in names:
                    self._columns[str(n)] = [r.get(n) for r in rows]
            elif isinstance(rows[0], (list, tuple)):
                width = max(len(r) for r in rows)
                names = list(columns or [f"column_{i + 1}" for i in range(width)])
                for i, n in enumerate(names):
                    self._columns[str(n)] = [r[i] if i < len(r) else None for r in rows]
        elif isinstance(data, Series):
            self._columns[data.name or "column_1"] = data.to_list()
        # Normalise column lengths.
        if self._columns:
            width = max(len(v) for v in self._columns.values())
            for k in self._columns:
                if len(self._columns[k]) < width:
                    self._columns[k] = self._columns[k] + [None] * (width - len(self._columns[k]))
        if schema:
            if isinstance(schema, dict):
                for name, dtype in schema.items():
                    self._columns.setdefault(str(name), [])
                self._dtypes = {str(k): _dtype_name(v) for k, v in schema.items()}
            elif isinstance(schema, (list, tuple)):
                self._columns = {str(k): self._columns.get(str(k), []) for k in schema}
        self._dtypes = {k: _infer_dtype(v) for k, v in self._columns.items()}

    @property
    def columns(self):
        return list(self._columns.keys())

    @property
    def dtypes(self):
        return [self._dtypes.get(c, "Object") for c in self.columns]

    @property
    def schema(self):
        return dict(self._dtypes)

    @property
    def height(self):
        if not self._columns:
            return 0
        return len(next(iter(self._columns.values())))

    @property
    def width(self):
        return len(self._columns)

    @property
    def shape(self):
        return (self.height, self.width)

    def __len__(self):
        return self.height

    def _rows(self):
        names = self.columns
        for i in range(self.height):
            yield {n: self._columns[n][i] for n in names}

    def __getitem__(self, item):
        if isinstance(item, str):
            return Series(self._columns[item], item, self._dtypes.get(item))
        if isinstance(item, (list, tuple)):
            return self.select(*item)
        if isinstance(item, slice):
            return DataFrame({k: v[item] for k, v in self._columns.items()})
        raise PolarsError(f"Unsupported selection: {type(item).__name__}")

    def __getattr__(self, name):
        if name.startswith("_"):
            raise AttributeError(name)
        cols = self.__dict__.get("_columns", {})
        if name in cols:
            return Series(cols[name], name, self.__dict__.get("_dtypes", {}).get(name))
        raise AttributeError(name)

    def get_column(self, name):
        return self[name]

    def select(self, *cols):
        flat = []
        for c in cols:
            if isinstance(c, (list, tuple)):
                flat.extend(c)
            else:
                flat.append(c)
        staged = []
        for item in flat:
            if isinstance(item, _Expr):
                label = str(item._label())
                if item._fn is None and item._name in self._columns:
                    staged.append((label, list(self._columns[item._name]), False))
                elif getattr(item, "_aggregate", False):
                    staged.append((label, [item._eval(self, None, 0, 0)], True))
                else:
                    staged.append((label, [item._eval(self, None, 0, i) for i in range(self.height)], False))
            elif isinstance(item, Series):
                staged.append((item.name or f"column_{len(staged) + 1}", item.to_list(), False))
            else:
                name = str(item)
                if name not in self._columns:
                    raise PolarsError(f"Column '{name}' not found")
                staged.append((name, list(self._columns[name]), False))
        non_agg = [len(vals) for _, vals, agg in staged if not agg]
        target = max(non_agg) if non_agg else (1 if staged else 0)
        out = {}
        for label, vals, agg in staged:
            if agg and target > 1:
                vals = vals * target
            elif not agg and len(vals) == 1 and target > 1:
                vals = vals * target
            out[label] = vals
        return DataFrame(out)

    def filter(self, *predicates):
        mask = [True] * self.height
        for pred in predicates:
            if callable(pred) and not isinstance(pred, _Expr):
                values = []
                for row in self._rows():
                    values.append(bool(pred(row)))
            elif isinstance(pred, _Expr):
                values = [bool(pred._eval(self, None, 0, i)) for i in range(self.height)]
            elif isinstance(pred, Series):
                values = [bool(v) for v in pred.to_list()]
            else:
                values = [bool(v) for v in pred]
            mask = [a and b for a, b in zip(mask, values)]
        return DataFrame({k: [v for v, keep in zip(col, mask) if keep] for k, col in self._columns.items()})

    def with_columns(self, *exprs, **kwargs):
        out = {k: list(v) for k, v in self._columns.items()}
        all_exprs = list(exprs)
        for name, value in kwargs.items():
            all_exprs.append(value if isinstance(value, _Expr) else (value if isinstance(value, Series) else lit(value)).alias(name))
        for expr in all_exprs:
            if isinstance(expr, Series):
                out[expr.name or f"column_{len(out) + 1}"] = expr.to_list()
                continue
            if not isinstance(expr, _Expr):
                raise PolarsError("with_columns expects Expr or Series")
            label = str(expr._label())
            if expr._fn is None and expr._name in self._columns:
                out[label] = list(self._columns[expr._name])
            else:
                out[label] = [expr._eval(self, None, 0, i) for i in range(self.height)]
        return DataFrame(out)

    def with_row_index(self, name="index", offset=0):
        out = self._columns.copy()
        out[name] = list(range(offset, offset + self.height))
        ordered = {name: out[name]}
        ordered.update(out)
        return DataFrame(ordered)

    def rename(self, mapping=None, **kwargs):
        mapping = dict(mapping or {})
        mapping.update(kwargs)
        return DataFrame({mapping.get(k, k): list(v) for k, v in self._columns.items()})

    def drop(self, *names):
        flat = [n for item in names for n in (item if isinstance(item, (list, tuple)) else [item])]
        return DataFrame({k: list(v) for k, v in self._columns.items() if k not in flat})

    def sort(self, by, descending=False, nulls_last=True):
        names = [by] if isinstance(by, str) else list(by)
        rows = list(self._rows())
        if isinstance(descending, (list, tuple)):
            desc = list(descending)
        else:
            desc = [descending] * len(names)
        for name, d in reversed(list(zip(names, desc))):
            rows.sort(key=lambda r: (r.get(name) is None, r.get(name)), reverse=bool(d))
        if not rows:
            return DataFrame({k: [] for k in self.columns})
        return DataFrame(rows)

    def head(self, n=5):
        return DataFrame({k: list(v[:n]) for k, v in self._columns.items()})

    def tail(self, n=5):
        return DataFrame({k: list(v[-n:]) for k, v in self._columns.items()})

    def slice(self, offset, length=None):
        if length is None:
            return DataFrame({k: list(v[offset:]) for k, v in self._columns.items()})
        return DataFrame({k: list(v[offset:offset + length]) for k, v in self._columns.items()})

    def unique(self, subset=None):
        names = self.columns if subset is None else ([subset] if isinstance(subset, str) else list(subset))
        seen = set()
        rows = []
        for row in self._rows():
            key = tuple(_hashable(row.get(n)) for n in names)
            if key not in seen:
                seen.add(key)
                rows.append(row)
        return DataFrame(rows, columns=self.columns) if rows else DataFrame({k: [] for k in self.columns})

    def drop_nulls(self, subset=None):
        names = self.columns if subset is None else ([subset] if isinstance(subset, str) else list(subset))
        rows = [row for row in self._rows() if all(row.get(n) is not None for n in names)]
        return DataFrame(rows, columns=self.columns) if rows else DataFrame({k: [] for k in self.columns})

    def group_by(self, by):
        return _GroupBy(self, by)

    groupby = group_by

    def join(self, other, on=None, left_on=None, right_on=None, how="inner"):
        if isinstance(on, str):
            left_key, right_key = on, on
        elif isinstance(on, (list, tuple)):
            left_key, right_key = list(on), list(on)
        else:
            left_key = left_on
            right_key = right_on
        left_keys = [left_key] if isinstance(left_key, str) else list(left_key or [])
        right_keys = [right_key] if isinstance(right_key, str) else list(right_key or [])
        if len(left_keys) != len(right_keys):
            raise PolarsError("join keys must have the same length")
        right_index = {}
        for row in other._rows():
            right_index.setdefault(tuple(_hashable(row.get(k)) for k in right_keys), []).append(row)
        out = []
        right_cols = [c for c in other.columns if c not in right_keys or how == "right"]
        for row in self._rows():
            key = tuple(_hashable(row.get(k)) for k in left_keys)
            matches = right_index.get(key, [])
            if matches:
                for rrow in matches:
                    merged = dict(row)
                    for c in right_cols:
                        if c in merged and how in ("inner", "left"):
                            merged[f"{c}_right"] = rrow.get(c)
                        else:
                            merged[c] = rrow.get(c)
                    out.append(merged)
            elif how in ("left", "outer", "full"):
                merged = dict(row)
                for c in right_cols:
                    merged.setdefault(c, None)
                out.append(merged)
            elif how == "semi" and matches:
                out.append(dict(row))
        if how in ("outer", "full"):
            left_set = {tuple(_hashable(row.get(k)) for k in left_keys) for row in self._rows()}
            for key, rows in right_index.items():
                if key not in left_set:
                    for rrow in rows:
                        merged = {c: None for c in self.columns}
                        for lk, rk in zip(left_keys, right_keys):
                            if lk in merged:
                                merged[lk] = rrow.get(rk)
                        for c in right_cols:
                            merged[c] = rrow.get(c)
                        out.append(merged)
        if not out:
            return DataFrame({k: [] for k in self.columns})
        return DataFrame(out)

    def to_dicts(self):
        return list(self._rows())

    def to_dict(self, as_series=True):
        if as_series:
            return {k: Series(v, k, self._dtypes.get(k)) for k, v in self._columns.items()}
        return {k: list(v) for k, v in self._columns.items()}

    def rows(self):
        return [tuple(row[c] for c in self.columns) for row in self._rows()]

    def item(self, row=None, column=None):
        if row is None and column is None:
            if self.height == 1 and self.width == 1:
                return self._columns[self.columns[0]][0]
            raise PolarsError("item() requires a single value")
        if column is None and isinstance(row, int):
            return self._columns[self.columns[0]][row]
        return self._columns[column][row]

    def null_count(self):
        return DataFrame({k: [sum(1 for x in v if x is None)] for k, v in self._columns.items()})

    def is_empty(self):
        return self.height == 0

    def describe(self):
        data = {"statistic": ["count", "null_count", "mean", "std", "min", "max"]}
        for c in self.columns:
            vals = [v for v in self._columns[c] if isinstance(v, (int, float)) and not isinstance(v, bool)]
            all_vals = [v for v in self._columns[c] if v is not None]
            mean = sum(vals) / len(vals) if vals else None
            std = statistics.pstdev(vals) if len(vals) > 1 else (0.0 if vals else None)
            data[c] = [
                len(all_vals),
                sum(1 for v in self._columns[c] if v is None),
                mean,
                std,
                min(all_vals) if all_vals and vals else None,
                max(all_vals) if all_vals and vals else None,
            ]
        return DataFrame(data)

    def write_csv(self, path, separator=",", include_header=True):
        rows = self._rows()
        with open(path, "w", newline="", encoding="utf-8") as f:
            writer = csv.writer(f, delimiter=separator)
            if include_header:
                writer.writerow(self.columns)
            for row in rows:
                writer.writerow(["" if row.get(c) is None else row.get(c) for c in self.columns])
        return None

    def write_json(self, path):
        with open(path, "w", encoding="utf-8") as f:
            _json.dump(self._rows(), f, ensure_ascii=False)
        return None

    write_ndjson = write_json

    def __repr__(self):
        rows = self.head(10)
        cols = self.columns
        cells = [[str("null" if row.get(c) is None else row.get(c)) for c in cols] for row in rows._rows()]
        widths = [max([len(c)] + [len(r[i]) for r in cells]) for i, c in enumerate(cols)] if cols else []
        def line(left, mid, right):
            return left + mid.join("─" * (w + 2) for w in widths) + right
        out = [f"shape: ({self.height}, {self.width})", line("┌", "┬", "┐")]
        out.append("│ " + " │ ".join(c.ljust(widths[i]) for i, c in enumerate(cols)) + " │")
        out.append(line("├", "┼", "┤"))
        for r in cells:
            out.append("│ " + " │ ".join(r[i].ljust(widths[i]) for i in range(len(cols))) + " │")
        out.append(line("└", "┴", "┘"))
        if self.height > 10:
            out.append(f"… {self.height - 10} more rows")
        return "\n".join(out)


def _hashable(value):
    if isinstance(value, list):
        return tuple(_hashable(v) for v in value)
    if isinstance(value, dict):
        return tuple(sorted((k, _hashable(v)) for k, v in value.items()))
    return value


def _dtype_name(dtype):
    return str(dtype)


def read_csv(source, separator=",", has_header=True, columns=None, infer_schema_length=100, **kwargs):
    if "sep" in kwargs:
        separator = kwargs["sep"]
    if "has_header" not in kwargs and "header" in kwargs:
        has_header = kwargs["header"]
    close = False
    if isinstance(source, (str, bytes, os_path_types())):
        f = open(source, "r", newline="", encoding="utf-8")
        close = True
    else:
        f = source
    try:
        reader = csv.reader(f, delimiter=separator)
        rows = [r for r in reader if r and any(cell != "" for cell in r)]
    finally:
        if close:
            f.close()
    if not rows:
        return DataFrame({c: [] for c in (columns or [])})
    if has_header and columns is None:
        names = rows[0]
        data_rows = rows[1:]
    else:
        data_rows = rows
        width = max(len(r) for r in data_rows) if data_rows else 0
        names = list(columns) if columns else [f"column_{i + 1}" for i in range(width)]
    width = len(names)
    parsed = []
    for r in data_rows:
        row = []
        for i in range(width):
            raw = r[i] if i < len(r) else ""
            if raw == "" or raw.lower() in ("null", "na", "nan"):
                row.append(None)
                continue
            try:
                row.append(int(raw))
            except ValueError:
                try:
                    row.append(float(raw))
                except ValueError:
                    if raw.lower() == "true":
                        row.append(True)
                    elif raw.lower() == "false":
                        row.append(False)
                    else:
                        row.append(raw)
        parsed.append(row)
    return DataFrame({names[i]: [r[i] for r in parsed] for i in range(width)})


def os_path_types():
    import os
    return os.PathLike


def read_json(source, **kwargs):
    close = False
    if isinstance(source, (str, bytes)) or isinstance(source, os_path_types()):
        f = open(source, "r", encoding="utf-8")
        close = True
    else:
        f = source
    try:
        data = _json.load(f)
    finally:
        if close:
            f.close()
    if isinstance(data, dict):
        # Polars writes column-oriented JSON for DataFrame.write_json in newer releases;
        # both layouts are accepted.
        if all(isinstance(v, list) for v in data.values()):
            return DataFrame(data)
        data = [data]
    if not isinstance(data, list):
        raise PolarsError("JSON input must contain an object or array of objects")
    return DataFrame(data)


read_ndjson = read_json


def from_dicts(rows, schema=None):
    return DataFrame(rows)


def from_dict(data, schema=None):
    return DataFrame(data, schema=schema)


def concat(items, how="vertical", rechunk=True):
    items = list(items)
    if not items:
        return DataFrame()
    if how == "horizontal":
        data = {}
        for i, df in enumerate(items):
            for k in df.columns:
                data[k if k not in data else f"{k}_{i}"] = list(df[k].to_list())
        return DataFrame(data)
    columns = list(items[0].columns)
    data = {c: [] for c in columns}
    for df in items:
        for c in columns:
            data[c].extend(df._columns.get(c, [None] * df.height))
    return DataFrame(data)


def concat_str(exprs, separator="", ignore_nulls=True):
    exprs = list(exprs)
    def evaluate(f, r, c, i):
        vals = [str(e._eval(f, r, c, i)) for e in exprs if e._eval(f, r, c, i) is not None]
        return separator.join(vals)
    return _Expr(fn=evaluate, name="concat_str")
