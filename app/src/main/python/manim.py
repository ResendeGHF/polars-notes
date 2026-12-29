"""A lightweight, pure-Python Manim-compatible animation layer.

Manim's native rendering stack (pycairo, ManimPango, ModernGL, Skia) has no
Android/arm64 wheel, so Polars Notes ships this dependency-free compatibility
layer for the everyday Manim workflow used in notebook cells::

    from manim import *

    class Demo(Scene):
        def construct(self):
            square = Square()
            circle = Circle(color=BLUE)
            self.play(Create(square))
            self.play(Transform(square, circle))
            self.wait()

It provides the common mobject geometry, text/math, ValueTracker, animation
and Scene APIs, renders frames with the bundled Matplotlib (or Pillow fallback)
to PNG/animated GIF under the notebook sandbox, and exposes a PNG preview to the
notebook rich-output renderer.  It is a compatibility layer, not a port of
Manim's full 3D/OpenGL renderer.
"""

from __future__ import annotations

import copy
import contextlib
import io
import math
import os
import re
import sys

__version__ = "xnotes-manim-compat-1"

TAU = 2.0 * math.pi
PI = math.pi
DEGREES = TAU / 360.0
DEFAULT_FONT_SIZE = 48
DEFAULT_STROKE_WIDTH = 4
DEFAULT_MOBJECT_DIRECTION_ABOVE = 0.5
DEFAULT_POINTWISE_BUFF = 0.08

try:  # numpy is bundled on-device; keep import optional for tiny host tests
    import numpy as np
except Exception:  # pragma: no cover - fallback for bare Python test hosts
    class _NumpyStub:
        @staticmethod
        def array(value, *args, **kwargs):
            return list(value)

        @staticmethod
        def sin(value):
            return math.sin(value)

        @staticmethod
        def cos(value):
            return math.cos(value)

        @staticmethod
        def pi():
            return PI

    np = _NumpyStub()


# --------------------------------------------------------------------------- vectors


class Vec(complex):
    """2D point/vector compatible with Manim's numpy-vector arithmetic."""

    def __new__(cls, value=0.0, y=None):
        if y is not None:
            return super().__new__(cls, float(value), float(y))
        if isinstance(value, complex):
            return super().__new__(cls, value.real, value.imag)
        if isinstance(value, (tuple, list)):
            x = float(value[0]) if len(value) > 0 else 0.0
            yy = float(value[1]) if len(value) > 1 else 0.0
            return super().__new__(cls, x, yy)
        if hasattr(value, "x") and hasattr(value, "y"):
            return super().__new__(cls, float(value.x), float(value.y))
        try:
            if len(value) >= 2:
                return super().__new__(cls, float(value[0]), float(value[1]))
        except Exception:
            pass
        return super().__new__(cls, complex(value))

    @property
    def x(self):
        return self.real

    @property
    def y(self):
        return self.imag

    @property
    def z(self):
        return 0.0

    def __getitem__(self, index):
        if isinstance(index, slice):
            return (self.real, self.imag, 0.0)[index]
        i = int(index)
        if i in (0, -3):
            return self.real
        if i in (1, -2):
            return self.imag
        if i in (2, -1):
            return 0.0
        raise IndexError("Vec index out of range")

    def __len__(self):
        return 3

    def __iter__(self):
        yield self.real
        yield self.imag
        yield 0.0

    def __add__(self, other):
        return Vec(complex(self) + complex(_as_vec(other)))

    def __radd__(self, other):
        return Vec(complex(_as_vec(other)) + complex(self))

    def __sub__(self, other):
        return Vec(complex(self) - complex(_as_vec(other)))

    def __rsub__(self, other):
        return Vec(complex(_as_vec(other)) - complex(self))

    def __mul__(self, other):
        if isinstance(other, (int, float)):
            return Vec(self.real * float(other), self.imag * float(other))
        if isinstance(other, (complex, Vec, tuple, list)):
            try:
                return Vec(complex(self) * complex(_as_vec(other)))
            except Exception:
                pass
        if hasattr(other, "__iter__"):
            try:
                return Vec(self.real * float(list(other)[0]), self.imag * float(list(other)[1]))
            except Exception:
                pass
        return NotImplemented

    def __rmul__(self, other):
        return self.__mul__(other)

    def __truediv__(self, other):
        if isinstance(other, (int, float)):
            return Vec(self.real / float(other), self.imag / float(other))
        return Vec(complex(self) / complex(_as_vec(other)))

    def __rtruediv__(self, other):
        return Vec(complex(_as_vec(other)) / complex(self))

    def __neg__(self):
        return Vec(-self.real, -self.imag)

    def __pos__(self):
        return Vec(self.real, self.imag)

    def __abs__(self):
        return math.hypot(self.real, self.imag)

    def __repr__(self):
        return f"Vec({self.real:g}, {self.imag:g})"


def _as_vec(value):
    if isinstance(value, Vec):
        return value
    if isinstance(value, complex):
        return Vec(value.real, value.imag)
    if isinstance(value, (int, float)):
        return Vec(float(value), 0.0)
    if isinstance(value, (tuple, list)):
        x = float(value[0]) if len(value) > 0 else 0.0
        y = float(value[1]) if len(value) > 1 else 0.0
        return Vec(x, y)
    if hasattr(value, "x") and hasattr(value, "y"):
        return Vec(value.x, value.y)
    return Vec(value)


def _lerp(a, b, t):
    return a + (b - a) * t


def _lerp_vec(a, b, t):
    return Vec(_lerp(a.x, b.x, t), _lerp(a.y, b.y, t))


ORIGIN = Vec(0.0, 0.0)
UP = Vec(0.0, 1.0)
DOWN = Vec(0.0, -1.0)
RIGHT = Vec(1.0, 0.0)
LEFT = Vec(-1.0, 0.0)
OUT = Vec(0.0, 0.0)
IN = Vec(0.0, 0.0)
UL = UP + LEFT
UR = UP + RIGHT
DL = DOWN + LEFT
DR = DOWN + RIGHT


# --------------------------------------------------------------------------- colours


_NAMED_COLORS = {
    "white": "#FFFFFF", "black": "#000000", "red": "#FF0000",
    "green": "#008000", "blue": "#0000FF", "yellow": "#FFFF00",
    "orange": "#FFA500", "purple": "#800080", "pink": "#FFC0CB",
    "gray": "#808080", "grey": "#808080", "cyan": "#00FFFF",
    "magenta": "#FF00FF", "brown": "#A52A2A", "gold": "#FFD700",
}


class ManimColor:
    """RGB colour wrapper accepting hex strings, names, ints and sequences."""

    def __init__(self, value="#FFFFFF"):
        if isinstance(value, ManimColor):
            self._rgb = value._rgb
            return
        if isinstance(value, str):
            text = value.strip()
            named = _NAMED_COLORS.get(text.lower())
            if named is not None:
                text = named
            if text.startswith("#"):
                text = text[1:]
            elif text.startswith("0x") or text.startswith("0X"):
                text = text[2:]
            if len(text) == 3:
                text = "".join(ch * 2 for ch in text)
            if len(text) == 8:
                text = text[:6]
            try:
                r = int(text[0:2], 16) / 255.0
                g = int(text[2:4], 16) / 255.0
                b = int(text[4:6], 16) / 255.0
                self._rgb = (r, g, b)
                return
            except Exception:
                self._rgb = (1.0, 1.0, 1.0)
                return
        if isinstance(value, int):
            self._rgb = (
                ((value >> 16) & 0xFF) / 255.0,
                ((value >> 8) & 0xFF) / 255.0,
                (value & 0xFF) / 255.0,
            )
            return
        if isinstance(value, (tuple, list)):
            vals = [float(x) for x in value[:3]] if len(value) >= 3 else [float(x) for x in value]
            if len(vals) < 3:
                vals = (vals + [1.0, 1.0, 1.0])[:3]
            if any(v > 1.0 for v in vals):
                vals = [v / 255.0 for v in vals]
            self._rgb = tuple(max(0.0, min(1.0, v)) for v in vals[:3])
            return
        self._rgb = (1.0, 1.0, 1.0)

    def to_rgb(self):
        return self._rgb

    def to_hex(self):
        r, g, b = (int(round(max(0.0, min(1.0, c)) * 255)) for c in self._rgb)
        return f"#{r:02X}{g:02X}{b:02X}"

    def __eq__(self, other):
        try:
            return self.to_rgb() == ManimColor(other).to_rgb()
        except Exception:
            return False

    def __hash__(self):
        return hash(self.to_rgb())

    def __repr__(self):
        return f"ManimColor('{self.to_hex()}')"


def _as_color(value):
    return value if isinstance(value, ManimColor) else ManimColor(value)


def _mix_color(a, b, t):
    ca, cb = _as_color(a).to_rgb(), _as_color(b).to_rgb()
    return ManimColor(tuple(_lerp(ca[i], cb[i], t) for i in range(3)))


def interpolate_color(color1, color2, alpha):
    return _mix_color(color1, color2, alpha)


def color_to_rgb(color):
    return _as_color(color).to_rgb()


def rgb_to_color(rgb):
    return ManimColor(rgb)


def color_to_hex(color):
    return _as_color(color).to_hex()


def hex_to_rgb(hex_code):
    return _as_color(hex_code).to_rgb()


def invert_color(color):
    r, g, b = _as_color(color).to_rgb()
    return ManimColor((1.0 - r, 1.0 - g, 1.0 - b))


def darken(color, factor=0.2):
    return _mix_color(color, BLACK, factor)


def lighten(color, factor=0.2):
    return _mix_color(color, WHITE, factor)


RED = ManimColor("#FC6255")
GREEN = ManimColor("#83C167")
BLUE = ManimColor("#58C4DD")
YELLOW = ManimColor("#FFFF00")
WHITE = ManimColor("#FFFFFF")
BLACK = ManimColor("#000000")
GREY = ManimColor("#888888")
GRAY = GREY
DARK_GREY = ManimColor("#444444")
DARK_GRAY = DARK_GREY
LIGHT_GREY = ManimColor("#BBBBBB")
LIGHT_GRAY = LIGHT_GREY
ORANGE = ManimColor("#FF862F")
PURPLE = ManimColor("#9A72AC")
PINK = ManimColor("#D14769")
TEAL = ManimColor("#5CD0B3")
GOLD = ManimColor("#F0AC5F")
MAROON = ManimColor("#BB5555")
NAVY = ManimColor("#1F6F8B")
DARK_BLUE = ManimColor("#236B8E")
DARK_BROWN = ManimColor("#736357")
LIGHT_BROWN = ManimColor("#CD853F")
PURE_RED = ManimColor("#FF0000")
PURE_GREEN = ManimColor("#00FF00")
PURE_BLUE = ManimColor("#0000FF")
PURE_CYAN = ManimColor("#00FFFF")
PURE_MAGENTA = ManimColor("#FF00FF")
PURE_YELLOW = ManimColor("#FFFF00")
PURE_ORANGE = ManimColor("#FFA500")
PURE_PINK = ManimColor("#FF69B4")
PURPLE_A = ManimColor("#E2D2E8")

for _name, _base in (
    ("RED", RED), ("GREEN", GREEN), ("BLUE", BLUE), ("YELLOW", YELLOW),
    ("TEAL", TEAL), ("GOLD", GOLD), ("PURPLE", PURPLE), ("MAROON", MAROON),
    ("ORANGE", ORANGE), ("PINK", PINK), ("GREY", GREY), ("GRAY", GREY),
):
    _rgb = _base.to_rgb()
    for _suffix, _mix_to, _amt in (
        ("_A", (1.0, 1.0, 1.0), 0.65),
        ("_B", (1.0, 1.0, 1.0), 0.38),
        ("_C", _rgb, 0.0),
        ("_D", (0.0, 0.0, 0.0), 0.28),
        ("_E", (0.0, 0.0, 0.0), 0.52),
    ):
        globals()[_name + _suffix] = ManimColor(tuple(_lerp(_rgb[i], _mix_to[i], _amt) for i in range(3)))
del _name, _base, _rgb, _suffix, _mix_to, _amt


# --------------------------------------------------------------------------- config


class ManimConfig:
    """Small attribute/dict-like config compatible with ``config.xxx`` access."""

    def __init__(self):
        self.pixel_width = 960
        self.pixel_height = 540
        self.frame_rate = 15
        self.frame_height = 8.0
        self.frame_width = 8.0 * self.pixel_width / self.pixel_height
        self.background_color = BLACK
        self.media_dir = "media"
        self.video_dir = os.path.join("media", "videos")
        self.images_dir = os.path.join("media", "images")
        self.output_file = None
        self.save_last_frame = True
        self.write_to_movie = True
        self.preview = False
        self.transparent = False
        self.verbosity = "WARNING"
        self.progress_bar = "none"
        self.disable_caching = True
        self.max_files_cached = 8
        self.quality = "medium_quality"

    def __getitem__(self, key):
        return getattr(self, key)

    def __setitem__(self, key, value):
        setattr(self, key, value)

    def get(self, key, default=None):
        return getattr(self, key, default)

    def update(self, values):
        for key, value in dict(values).items():
            setattr(self, key, value)


config = ManimConfig()


@contextlib.contextmanager
def tempconfig(temp):
    values = dict(temp) if isinstance(temp, dict) else temp.__dict__
    old = {}
    for key, value in values.items():
        old[key] = getattr(config, key, None)
        setattr(config, key, value)
    try:
        yield
    finally:
        for key, value in old.items():
            setattr(config, key, value)


# --------------------------------------------------------------------------- rate functions


def linear(t):
    return t


def smooth(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3.0 - 2.0 * t)


def smoothstep(t):
    return smooth(t)


def smootherstep(t):
    t = max(0.0, min(1.0, t))
    return 6 * t ** 5 - 15 * t ** 4 + 10 * t ** 3


def rush_into(t):
    t = max(0.0, min(1.0, t))
    return 2 * smooth(t / 2.0)


def rush_from(t):
    t = max(0.0, min(1.0, t))
    return 2 * smooth((t + 1.0) / 2.0) - 1.0


def slow_into(t):
    t = max(0.0, min(1.0, t))
    return math.sqrt(1.0 - (1.0 - t) ** 2)


def double_smooth(t):
    t = max(0.0, min(1.0, t))
    return 0.5 * (smooth(2 * t) if t < 0.5 else 1.0 + smooth(2 * t - 1.0))


def there_and_back(t):
    t = max(0.0, min(1.0, t))
    return smooth(2 * t) if t <= 0.5 else smooth(2 - 2 * t)


def there_and_back_with_pause(t, pause_ratio=1.0 / 3.0):
    t = max(0.0, min(1.0, t))
    pause = pause_ratio / 2.0
    if t < pause:
        return smooth(t / pause)
    if t > 1.0 - pause:
        return smooth((1.0 - t) / pause)
    return 1.0


def running_start(t, pull_factor=-0.5):
    t = max(0.0, min(1.0, t))
    return smooth(t) + pull_factor * t * (1 - t)


def wiggle(t, wiggles=2):
    t = max(0.0, min(1.0, t))
    return there_and_back(t) * math.sin(wiggles * PI * t)


def not_quite_there(func=smooth, proportion=0.7):
    def result(t):
        return proportion * func(t)
    return result


def squish_rate_func(func, a=0.4, b=0.6):
    def result(t):
        if t <= a:
            return 0.0
        if t >= b:
            return 1.0
        return func((t - a) / (b - a))
    return result


def unit_interval(t):
    return max(0.0, min(1.0, t))


# --------------------------------------------------------------------------- mobjects


def _sample_circle(radius, start=0.0, end=TAU, segments=64, center=ORIGIN):
    out = []
    n = max(2, int(segments))
    for i in range(n + 1):
        a = start + (end - start) * i / n
        out.append(Vec(center.x + radius * math.cos(a), center.y + radius * math.sin(a)))
    return out


def _rect_path(width, height, center=ORIGIN):
    hw, hh = width / 2.0, height / 2.0
    if hw <= 0 or hh <= 0:
        return []
    p = [
        Vec(center.x - hw, center.y - hh),
        Vec(center.x + hw, center.y - hh),
        Vec(center.x + hw, center.y + hh),
        Vec(center.x - hw, center.y + hh),
        Vec(center.x - hw, center.y - hh),
    ]
    return [p]


def _rounded_rect_path(width, height, radius, center=ORIGIN, segments=6):
    hw, hh = width / 2.0, height / 2.0
    r = max(0.0, min(float(radius), hw, hh))
    if r <= 1e-6:
        return _rect_path(width, height, center)
    pts = []
    corners = [
        (hw - r, hh - r, 0.0, PI / 2.0),
        (-hw + r, hh - r, PI / 2.0, PI),
        (-hw + r, -hh + r, PI, 3.0 * PI / 2.0),
        (hw - r, -hh + r, 3.0 * PI / 2.0, TAU),
    ]
    if r >= min(hw, hh) - 1e-9:
        corner_offset = -PI / 4.0
        corners = [
            (0.0, 0.0, 0.0, TAU),
        ]
    for cx, cy, a0, a1 in corners:
        for i in range(segments + 1):
            a = a0 + (a1 - a0) * i / segments
            pts.append(Vec(center.x + cx + r * math.cos(a), center.y + cy + r * math.sin(a)))
    if r >= min(hw, hh) - 1e-9:
        return [pts]
    pts.append(pts[0])
    return [pts]


class Mobject:
    """Base object for everything that can be placed into a Scene."""

    def __init__(self, color=WHITE, **kwargs):
        self.submobjects = []
        self._paths = []
        self._text = None
        self._tex = False
        self._font_size = float(DEFAULT_FONT_SIZE)
        self._text_width = 0.0
        self._text_height = 0.0
        self._text_center = ORIGIN
        self._rotation = 0.0
        self._stroke_color = _as_color(color)
        self._stroke_opacity = 1.0
        self._stroke_width = float(DEFAULT_STROKE_WIDTH)
        self._fill_color = _as_color(color)
        self._fill_opacity = 0.0
        self._opacity = 1.0
        self._draw_progress = 1.0
        self._z_index = 0
        self._dashed = False
        self._dash_length = 0.12
        self._dash_gap = 0.08
        self._updaters = []
        self._value = None
        for key, value in kwargs.items():
            if key in ("font_size",):
                setattr(self, key if key.startswith("_") else "_" + key, value)
            elif key in ("stroke_width", "fill_opacity", "stroke_opacity", "z_index"):
                setattr(self, "_" + key, value)

    # ---- hierarchy ----

    def _leaves(self):
        own = bool(self._paths) or self._text is not None
        if own:
            yield self
        for child in self.submobjects:
            yield from child._leaves()

    def _subtree_all(self):
        yield self
        for child in self.submobjects:
            yield from child._subtree_all()

    def add(self, *mobjects):
        for mob in mobjects:
            if mob is not None and mob not in self.submobjects:
                self.submobjects.append(mob)
        return self

    def remove(self, *mobjects):
        for mob in mobjects:
            if mob in self.submobjects:
                self.submobjects.remove(mob)
        return self

    def copy(self):
        return copy.deepcopy(self)

    def become(self, mobject):
        _copy_into(self, mobject)
        return self

    def set(self, **kwargs):
        """Set mobject attributes/properties; mirrors Manim's ``.set(...)`` helper."""
        for key, value in kwargs.items():
            if key == "color":
                self.set_color(value)
            elif key == "fill_color":
                self.set_fill(color=value, opacity=self._fill_opacity if self._fill_opacity > 0 else 1.0)
            elif key == "fill_opacity":
                self.set_fill(opacity=value)
            elif key == "stroke_color":
                self.set_stroke(color=value)
            elif key == "stroke_width":
                self.set_stroke(width=value)
            elif key == "stroke_opacity":
                self.set_stroke(opacity=value)
            elif key == "z_index":
                self.set_z_index(value)
            else:
                setattr(self, key, value)
        return self

    # ---- bounding boxes and placement ----

    def _own_bbox(self):
        if self._text is not None:
            cx, cy = self._text_center.x, self._text_center.y
            hw, hh = self._text_width / 2.0, self._text_height / 2.0
            return (cx - hw, cx + hw, cy - hh, cy + hh)
        if not self._paths:
            return None
        xs = [p.x for path in self._paths for p in path]
        ys = [p.y for path in self._paths for p in path]
        if not xs:
            return None
        return (min(xs), max(xs), min(ys), max(ys))

    def _bbox(self):
        boxes = [leaf._own_bbox() for leaf in self._leaves()]
        boxes = [b for b in boxes if b is not None]
        if not boxes:
            return (0.0, 0.0, 0.0, 0.0)
        return (
            min(b[0] for b in boxes),
            max(b[1] for b in boxes),
            min(b[2] for b in boxes),
            max(b[3] for b in boxes),
        )

    def get_bounding_box(self):
        l, r, b, t = self._bbox()
        return [Vec(l, b), Vec(r, t)]

    def get_width(self):
        l, r, _, _ = self._bbox()
        return r - l

    def get_height(self):
        _, _, b, t = self._bbox()
        return t - b

    @property
    def width(self):
        return self.get_width()

    @property
    def height(self):
        return self.get_height()

    def get_center(self):
        l, r, b, t = self._bbox()
        return Vec((l + r) / 2.0, (b + t) / 2.0)

    def get_center_of_mass(self):
        return self.get_center()

    def get_left(self):
        return Vec(self._bbox()[0], self.get_center().y)

    def get_right(self):
        return Vec(self._bbox()[1], self.get_center().y)

    def get_bottom(self):
        return Vec(self.get_center().x, self._bbox()[2])

    def get_top(self):
        return Vec(self.get_center().x, self._bbox()[3])

    def get_critical_point(self, direction=ORIGIN):
        d = _as_vec(direction)
        l, r, b, t = self._bbox()
        cx = (l + r) / 2.0
        cy = (b + t) / 2.0
        if abs(d.x) > 1e-9:
            x = r if d.x > 0 else l
        else:
            x = cx
        if abs(d.y) > 1e-9:
            y = t if d.y > 0 else b
        else:
            y = cy
        return Vec(x, y)

    def get_corner(self, corner=DL):
        return self.get_critical_point(corner)

    def get_edge_center(self, direction=UP):
        return self.get_critical_point(direction)

    def move_to(self, point_or_mobject, aligned_edge=ORIGIN):
        target = point_or_mobject.get_critical_point(aligned_edge) if isinstance(point_or_mobject, Mobject) else _as_vec(point_or_mobject)
        delta = target - self.get_critical_point(aligned_edge)
        self.shift(delta)
        return self

    def shift(self, *vectors):
        if not vectors:
            return self
        if len(vectors) == 2 and all(isinstance(v, (int, float)) for v in vectors):
            delta = Vec(float(vectors[0]), float(vectors[1]))
        else:
            delta = Vec(0.0, 0.0)
            for v in vectors:
                delta = delta + _as_vec(v)
        if delta.x == 0.0 and delta.y == 0.0:
            return self
        if self._paths:
            self._paths = [[p + delta for p in path] for path in self._paths]
        if hasattr(self, "_start_point"):
            self._start_point = self._start_point + delta
        if hasattr(self, "_end_point"):
            self._end_point = self._end_point + delta
        if self._text is not None:
            self._text_center = self._text_center + delta
        for child in self.submobjects:
            child.shift(delta)
        return self

    def scale(self, scale_factor, about_point=None, about_edge=None, **kwargs):
        factor = float(scale_factor)
        if about_point is None:
            if about_edge is not None:
                about_point = self.get_critical_point(about_edge)
            else:
                about_point = self.get_center()
        point = _as_vec(about_point)
        if abs(factor - 1.0) > 1e-12:
            if self._paths:
                self._paths = [[point + (p - point) * factor for p in path] for path in self._paths]
            if hasattr(self, "_start_point"):
                self._start_point = point + (self._start_point - point) * factor
            if hasattr(self, "_end_point"):
                self._end_point = point + (self._end_point - point) * factor
            if self._text is not None:
                self._text_center = point + (self._text_center - point) * factor
                self._text_width *= abs(factor)
                self._text_height *= abs(factor)
                self._font_size *= abs(factor)
            for child in self.submobjects:
                child.scale(factor, about_point=point)
        return self

    def rotate(self, angle, axis=OUT, about_point=None, **kwargs):
        if about_point is None:
            about_point = self.get_center()
        point = _as_vec(about_point)
        rot = complex(math.cos(float(angle)), math.sin(float(angle)))
        if self._paths:
            self._paths = [[point + (p - point) * rot for p in path] for path in self._paths]
        if hasattr(self, "_start_point"):
            self._start_point = point + (self._start_point - point) * rot
        if hasattr(self, "_end_point"):
            self._end_point = point + (self._end_point - point) * rot
        if self._text is not None:
            self._text_center = point + (self._text_center - point) * rot
        self._rotation += float(angle)
        for child in self.submobjects:
            child.rotate(angle, axis=axis, about_point=point)
        return self

    def flip(self, axis=UP, about_point=None):
        if about_point is None:
            about_point = self.get_center()
        point = _as_vec(about_point)
        ax = _as_vec(axis)
        if self._paths:
            new_paths = []
            for path in self._paths:
                new_path = []
                for p in path:
                    dx, dy = p.x - point.x, p.y - point.y
                    if abs(ax.x) > abs(ax.y):
                        dx = -dx
                    else:
                        dy = -dy
                    new_path.append(Vec(point.x + dx, point.y + dy))
                new_paths.append(new_path)
            self._paths = new_paths
        if self._text is not None:
            dx, dy = self._text_center.x - point.x, self._text_center.y - point.y
            if abs(ax.x) > abs(ax.y):
                dx = -dx
            else:
                dy = -dy
            self._text_center = Vec(point.x + dx, point.y + dy)
        for child in self.submobjects:
            child.flip(axis, about_point=point)
        return self

    def set_width(self, width):
        w = self.get_width()
        if w > 1e-9:
            self.scale(float(width) / w)
        return self

    def set_height(self, height):
        h = self.get_height()
        if h > 1e-9:
            self.scale(float(height) / h)
        return self

    def stretch_to_fit_width(self, width):
        return self.set_width(width)

    def stretch_to_fit_height(self, height):
        return self.set_height(height)

    def match_width(self, mobject):
        return self.set_width(mobject.get_width())

    def match_height(self, mobject):
        return self.set_height(mobject.get_height())

    def match_color(self, mobject):
        return self.set_color(mobject._stroke_color)

    def next_to(self, mobject_or_point, direction=RIGHT, buff=DEFAULT_POINTWISE_BUFF, aligned_edge=ORIGIN, **kwargs):
        if isinstance(mobject_or_point, Mobject):
            ref_l, ref_r, ref_b, ref_t = mobject_or_point._bbox()
        else:
            pt = _as_vec(mobject_or_point)
            ref_l = ref_r = pt.x
            ref_b = ref_t = pt.y
        d = _as_vec(direction)
        l, r, b, t = self._bbox()
        delta = Vec(0.0, 0.0)
        if abs(d.x) > 1e-9:
            if d.x > 0:
                delta = Vec(delta.x + (ref_r + buff - l), delta.y)
            else:
                delta = Vec(delta.x + (ref_l - buff - r), delta.y)
        if abs(d.y) > 1e-9:
            if d.y > 0:
                delta = Vec(delta.x, delta.y + (ref_t + buff - b))
            else:
                delta = Vec(delta.x, delta.y + (ref_b - buff - t))
        if abs(d.x) <= 1e-9 and abs(d.y) <= 1e-9:
            delta = Vec((ref_l + ref_r) / 2.0 - (l + r) / 2.0, (ref_b + ref_t) / 2.0 - (b + t) / 2.0)
        self.shift(delta)
        return self

    def to_edge(self, direction=LEFT, buff=0.5, **kwargs):
        d = _as_vec(direction)
        half_w = float(getattr(config, "frame_width", 14.222222)) / 2.0
        half_h = float(getattr(config, "frame_height", 8.0)) / 2.0
        l, r, b, t = self._bbox()
        dx = 0.0
        dy = 0.0
        if abs(d.x) > 1e-9:
            dx = (-half_w + buff - l) if d.x < 0 else (half_w - buff - r)
        if abs(d.y) > 1e-9:
            dy = (-half_h + buff - b) if d.y < 0 else (half_h - buff - t)
        self.shift(Vec(dx, dy))
        return self

    def to_corner(self, corner=UL, buff=0.5, **kwargs):
        return self.to_edge(corner, buff=buff)

    def align_to(self, mobject_or_point, direction=ORIGIN):
        if isinstance(mobject_or_point, Mobject):
            target = mobject_or_point.get_critical_point(direction)
        else:
            target = _as_vec(mobject_or_point)
        source = self.get_critical_point(direction)
        self.shift(target - source)
        return self

    def center(self):
        return self.move_to(ORIGIN)

    def set_x(self, x):
        return self.shift(Vec(float(x) - self.get_center().x, 0.0))

    def set_y(self, y):
        return self.shift(Vec(0.0, float(y) - self.get_center().y))

    # ---- styling ----

    def set_color(self, color=WHITE, family=True):
        c = _as_color(color)
        self._stroke_color = c
        self._fill_color = c
        if family:
            for child in self.submobjects:
                child.set_color(c, family=True)
        return self

    def set_fill(self, color=None, opacity=None, family=True):
        if color is not None:
            self._fill_color = _as_color(color)
            if opacity is None and self._fill_opacity <= 0.0:
                self._fill_opacity = 1.0
        if opacity is not None:
            self._fill_opacity = max(0.0, min(1.0, float(opacity)))
        if family:
            for child in self.submobjects:
                child.set_fill(color=color, opacity=opacity, family=True)
        return self

    def set_stroke(self, color=None, width=None, opacity=None, family=True, **kwargs):
        if color is not None:
            self._stroke_color = _as_color(color)
            if opacity is None and self._stroke_opacity <= 0.0:
                self._stroke_opacity = 1.0
        if width is not None:
            self._stroke_width = max(0.0, float(width))
        if opacity is not None:
            self._stroke_opacity = max(0.0, min(1.0, float(opacity)))
        if family:
            for child in self.submobjects:
                child.set_stroke(color=color, width=width, opacity=opacity, family=True)
        return self

    def set_opacity(self, opacity, family=True):
        value = max(0.0, min(1.0, float(opacity)))
        self._opacity = value
        if family:
            for child in self.submobjects:
                child.set_opacity(value, family=True)
        return self

    def set_z_index(self, z_index, family=True):
        self._z_index = float(z_index)
        if family:
            for child in self.submobjects:
                child.set_z_index(z_index, family=True)
        return self

    def add_updater(self, update_function, index=None, call_with_time=True):
        if index is None:
            self._updaters.append((update_function, call_with_time))
        else:
            self._updaters.insert(index, (update_function, call_with_time))
        return self

    def remove_updater(self, update_function):
        self._updaters = [u for u in self._updaters if u[0] is not update_function]
        return self

    def clear_updaters(self):
        self._updaters.clear()
        return self

    def apply_function(self, function, **kwargs):
        if self._paths:
            new_paths = []
            for path in self._paths:
                out = []
                for p in path:
                    try:
                        out.append(_as_vec(function(p)))
                    except Exception:
                        try:
                            out.append(_as_vec(function(p.x, p.y)))
                        except Exception:
                            out.append(p)
                new_paths.append(out)
            self._paths = new_paths
        for child in self.submobjects:
            child.apply_function(function, **kwargs)
        return self

    def point_from_proportion(self, alpha):
        t = max(0.0, min(1.0, float(alpha)))
        pts = []
        for path in self._paths:
            pts.extend(path)
        if not pts:
            return self.get_center()
        if len(pts) == 1:
            return pts[0]
        lengths = [abs(pts[i + 1] - pts[i]) for i in range(len(pts) - 1)]
        total = sum(lengths)
        if total <= 1e-12:
            return pts[0]
        target = total * t
        acc = 0.0
        for i, seg in enumerate(lengths):
            if acc + seg >= target and seg > 0:
                f = (target - acc) / seg
                return pts[i] + (pts[i + 1] - pts[i]) * f
            acc += seg
        return pts[-1]

    def get_start(self):
        pts = [p for path in self._paths for p in path]
        return pts[0] if pts else self.get_center()

    def get_end(self):
        pts = [p for path in self._paths for p in path]
        return pts[-1] if pts else self.get_center()

    def get_tex_string(self):
        return self._text or ""

    @property
    def animate(self):
        return _AnimateProxy(self)

    # ---- notebook rich output ----

    def _repr_png_(self):
        try:
            scene = Scene()
            scene.add(self)
            data = scene._render_png_bytes()
            if data:
                return data
        except Exception:
            pass
        return None

    def __repr__(self):
        return f"{self.__class__.__name__}(center={self.get_center()!r})"


class Group(Mobject):
    def __init__(self, *mobjects, **kwargs):
        super().__init__(**kwargs)
        self.submobjects = list(mobjects)

    def arrange(self, direction=RIGHT, buff=DEFAULT_POINTWISE_BUFF, center=True, **kwargs):
        d = _as_vec(direction)
        if not self.submobjects:
            return self
        cursor = 0.0
        horizontal = abs(d.x) >= abs(d.y)
        for i, mob in enumerate(self.submobjects):
            if i == 0:
                pos = Vec(0.0, 0.0)
            else:
                if horizontal:
                    prev = self.submobjects[i - 1]
                    gap = prev.get_width() / 2.0 + mob.get_width() / 2.0 + buff
                    cursor += gap * (1.0 if d.x >= 0 else -1.0)
                    pos = Vec(cursor, 0.0)
                else:
                    prev = self.submobjects[i - 1]
                    gap = prev.get_height() / 2.0 + mob.get_height() / 2.0 + buff
                    cursor += gap * (1.0 if d.y >= 0 else -1.0)
                    pos = Vec(0.0, cursor)
            mob.move_to(pos)
        if center:
            self.move_to(ORIGIN)
        return self

    def arrange_in_grid(self, rows=None, cols=None, buff=0.25, **kwargs):
        n = len(self.submobjects)
        if n == 0:
            return self
        if rows is None and cols is None:
            cols = int(math.ceil(math.sqrt(n)))
        if cols is None:
            cols = int(math.ceil(n / max(1, int(rows or 1))))
        rows_n = int(math.ceil(n / max(1, cols)))
        cell_w = max((m.get_width() for m in self.submobjects), default=1.0) + buff
        cell_h = max((m.get_height() for m in self.submobjects), default=1.0) + buff
        total_w = cols * cell_w
        total_h = rows_n * cell_h
        for i, mob in enumerate(self.submobjects):
            r = i // cols
            c = i % cols
            mob.move_to(Vec(
                -total_w / 2.0 + cell_w * (c + 0.5),
                total_h / 2.0 - cell_h * (r + 0.5),
            ))
        return self

    def __iter__(self):
        return iter(self.submobjects)

    def __len__(self):
        return len(self.submobjects)

    def __getitem__(self, index):
        return self.submobjects[index]


class VGroup(Group):
    pass


class VMobject(Mobject):
    pass


# ---- geometry shims ----


class Circle(VMobject):
    def __init__(self, radius=1.0, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        self.radius = float(radius)
        self._paths = [_sample_circle(self.radius, center=ORIGIN)]


class Arc(VMobject):
    def __init__(self, radius=1.0, start_angle=0.0, angle=TAU / 4.0, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        self.radius = float(radius)
        self.start_angle = float(start_angle)
        self.angle = float(angle)
        self._paths = [_sample_circle(self.radius, start=self.start_angle, end=self.start_angle + self.angle)]


class Annulus(VMobject):
    def __init__(self, inner_radius=1.0, outer_radius=2.0, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        self._paths = [
            _sample_circle(float(outer_radius)),
            list(reversed(_sample_circle(float(inner_radius)))),
        ]


class Sector(VMobject):
    def __init__(self, radius=1.0, start_angle=0.0, angle=TAU / 4.0, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        arc = _sample_circle(float(radius), start=float(start_angle), end=float(start_angle) + float(angle))
        if arc:
            arc.append(ORIGIN)
            arc.append(arc[0])
        self._paths = [arc]


class Ellipse(VMobject):
    def __init__(self, width=2.0, height=1.0, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        cx = 0.0
        cy = 0.0
        pts = []
        for i in range(65):
            a = TAU * i / 64.0
            pts.append(Vec(cx + width / 2.0 * math.cos(a), cy + height / 2.0 * math.sin(a)))
        self._paths = [pts]


class Dot(VMobject):
    def __init__(self, point=ORIGIN, radius=0.08, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        self._paths = [_sample_circle(float(radius), center=_as_vec(point), segments=24)]
        self._fill_color = _as_color(color)
        self._fill_opacity = 1.0
        self._stroke_opacity = 0.0
        self.radius = float(radius)


class Rectangle(VMobject):
    def __init__(self, width=4.0, height=2.0, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        self._rect_w = float(width)
        self._rect_h = float(height)
        self._paths = _rect_path(self._rect_w, self._rect_h)


class Square(Rectangle):
    def __init__(self, side_length=2.0, color=WHITE, **kwargs):
        super().__init__(width=side_length, height=side_length, color=color, **kwargs)


class RoundedRectangle(VMobject):
    def __init__(self, corner_radius=0.5, width=None, height=None, color=WHITE, **kwargs):
        if width is None:
            width = kwargs.pop("width", 4.0) if "width" in kwargs else 4.0
        if height is None:
            height = kwargs.pop("height", 2.0) if "height" in kwargs else 2.0
        super().__init__(color=color, **kwargs)
        self._paths = _rounded_rect_path(float(width), float(height), float(corner_radius))


class Polygon(VMobject):
    def __init__(self, *vertices, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        pts = [_as_vec(v) for v in vertices]
        if pts:
            pts.append(pts[0])
        self._paths = [pts] if pts else []


class Triangle(Polygon):
    def __init__(self, color=WHITE, **kwargs):
        if "radius" in kwargs:
            radius = float(kwargs.pop("radius"))
        else:
            radius = 1.0
        start = PI / 2.0
        pts = [Vec(radius * math.cos(start + i * TAU / 3.0), radius * math.sin(start + i * TAU / 3.0)) for i in range(3)]
        super().__init__(*pts, color=color, **kwargs)


class RegularPolygon(Polygon):
    def __init__(self, n=6, radius=1.0, start_angle=None, color=WHITE, **kwargs):
        n = int(n)
        if start_angle is None:
            start_angle = PI / 2.0 if n == 3 else 0.0
        pts = [Vec(radius * math.cos(float(start_angle) + i * TAU / n), radius * math.sin(float(start_angle) + i * TAU / n)) for i in range(n)]
        super().__init__(*pts, color=color, **kwargs)


class Line(VMobject):
    def __init__(self, start=LEFT, end=RIGHT, buff=0.0, color=WHITE, stroke_width=DEFAULT_STROKE_WIDTH, **kwargs):
        super().__init__(color=color, **kwargs)
        a = _as_vec(start)
        b = _as_vec(end)
        v = b - a
        length = abs(v)
        if length > 1e-12 and buff:
            unit = Vec(v.x / length, v.y / length)
            a = a + unit * min(float(buff), length / 2.0)
            b = b - unit * min(float(buff), length / 2.0)
        self._start_point = a
        self._end_point = b
        self._paths = [[a, b]]
        self._stroke_width = float(stroke_width)

    def get_start(self):
        return self._start_point

    def get_end(self):
        return self._end_point

    def get_vector(self):
        return self._end_point - self._start_point


class DashedLine(Line):
    def __init__(self, start=LEFT, end=RIGHT, dash_length=0.05, dashed_ratio=0.5, **kwargs):
        super().__init__(start=start, end=end, **kwargs)
        self._dashed = True
        self._dash_length = float(dash_length)
        self._dash_gap = float(dash_length) * max(0.05, (1.0 / max(0.05, float(dashed_ratio)) - 1.0))


class Arrow(Line):
    def __init__(self, start=LEFT, end=RIGHT, buff=0.25, tip_length=0.35, color=WHITE, stroke_width=DEFAULT_STROKE_WIDTH, **kwargs):
        super().__init__(start=start, end=end, buff=buff, color=color, stroke_width=stroke_width, **kwargs)
        a = _as_vec(start)
        b = _as_vec(end)
        v = b - a
        length = abs(v)
        if length <= 1e-9:
            self._paths = []
            return
        unit = Vec(v.x / length, v.y / length)
        tip = b
        base = tip - unit * float(tip_length)
        perp = Vec(-unit.y, unit.x)
        half = float(tip_length) * 0.45
        triangle = [tip, base + perp * half, base - perp * half, tip]
        self._paths = [[self._start_point, base], triangle]
        self._fill_color = _as_color(color)
        self._fill_opacity = 1.0
        self._stroke_color = _as_color(color)
        self._stroke_opacity = 1.0


class DoubleArrow(Arrow):
    def __init__(self, start=LEFT, end=RIGHT, buff=0.25, tip_length=0.35, color=WHITE, **kwargs):
        super().__init__(start=start, end=end, buff=buff, tip_length=tip_length, color=color, **kwargs)
        a = _as_vec(start)
        b = _as_vec(end)
        v = b - a
        length = abs(v)
        if length <= 1e-9:
            return
        unit = Vec(v.x / length, v.y / length)
        perp = Vec(-unit.y, unit.x)
        base_start = self._start_point + unit * float(tip_length)
        half = float(tip_length) * 0.45
        start_tri = [self._start_point, base_start + perp * half, base_start - perp * half, self._start_point]
        self._paths = [[base_start, self._end_point], start_tri, self._paths[-1]]


class Vector(Arrow):
    def __init__(self, direction=RIGHT, **kwargs):
        super().__init__(ORIGIN, _as_vec(direction), buff=kwargs.pop("buff", 0.0), **kwargs)


class SurroundingRectangle(VGroup):
    def __init__(self, mobject, color=YELLOW, buff=0.1, corner_radius=0.0, **kwargs):
        super().__init__()
        l, r, b, t = mobject._bbox()
        w = max(1e-6, r - l + 2 * buff)
        h = max(1e-6, t - b + 2 * buff)
        if corner_radius and float(corner_radius) > 0:
            box = RoundedRectangle(corner_radius=corner_radius, width=w, height=h, color=color)
        else:
            box = Rectangle(width=w, height=h, color=color)
        box.move_to(Vec((l + r) / 2.0, (b + t) / 2.0))
        self.add(box)


class BackgroundRectangle(VGroup):
    def __init__(self, mobject, color=BLACK, buff=0.3, opacity=0.75, **kwargs):
        super().__init__()
        l, r, b, t = mobject._bbox()
        box = Rectangle(width=max(1e-6, r - l + 2 * buff), height=max(1e-6, t - b + 2 * buff), color=color)
        box.move_to(Vec((l + r) / 2.0, (b + t) / 2.0))
        box.set_fill(color, opacity=opacity)
        box.set_stroke(opacity=0)
        self.add(box)


class Angle(VMobject):
    def __init__(self, line1, line2, radius=1.0, other_angle=False, dot=False, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        p = line1.get_end()
        q = line2.get_start()
        center = p
        if abs(p - q) > 1e-6:
            center = (p + q) / 2.0
        self._paths = [_sample_circle(float(radius), start=0.0, end=PI / 2.0, center=center)]


class RightAngle(Angle):
    pass


# ---- text, TeX and numbers ----


def _estimate_text(text, font_size):
    lines = str(text).split("\n")
    longest = max((len(line) for line in lines), default=0)
    width = max(0.25, longest * float(font_size) * 0.0058)
    height = max(0.18, len(lines) * float(font_size) * 0.012)
    return width, height


class Text(VMobject):
    def __init__(self, text="", font_size=DEFAULT_FONT_SIZE, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        self._text = str(text)
        self._tex = False
        self._font_size = float(font_size)
        self._text_width, self._text_height = _estimate_text(self._text, self._font_size)
        self._text_center = ORIGIN
        self._fill_color = _as_color(color)
        self._fill_opacity = 1.0
        self._stroke_opacity = 0.0


class MarkupText(Text):
    def __init__(self, text="", font_size=DEFAULT_FONT_SIZE, color=WHITE, **kwargs):
        clean = re.sub(r"<[^>]+>", "", str(text))
        super().__init__(clean, font_size=font_size, color=color, **kwargs)


class MathTex(VMobject):
    def __init__(self, *tex_strings, font_size=DEFAULT_FONT_SIZE, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        if len(tex_strings) == 1:
            raw = str(tex_strings[0])
        else:
            raw = r"\, ".join(str(s) for s in tex_strings)
        self._text = raw
        self._tex = True
        self._font_size = float(font_size)
        visible_len = len(re.sub(r"\\[A-Za-z]+|[{}^_]", "", raw)) + 1
        self._text_width = max(0.25, visible_len * self._font_size * 0.0058)
        self._text_height = max(0.18, self._font_size * 0.012)
        self._text_center = ORIGIN
        self._fill_color = _as_color(color)
        self._fill_opacity = 1.0
        self._stroke_opacity = 0.0


class Tex(MathTex):
    def __init__(self, *tex_strings, **kwargs):
        super().__init__(*tex_strings, **kwargs)
        self._tex = False


class TexText(Text):
    pass


class Title(Text):
    def __init__(self, text="", **kwargs):
        kwargs.setdefault("font_size", 72)
        super().__init__(text, **kwargs)


class DecimalNumber(Text):
    def __init__(self, number=0, num_decimal_places=2, include_sign=False, color=WHITE, font_size=DEFAULT_FONT_SIZE, **kwargs):
        self._value = float(number)
        self._num_decimal_places = int(num_decimal_places)
        self._include_sign = bool(include_sign)
        super().__init__(self._format_value(), font_size=font_size, color=color, **kwargs)
        self._value = float(number)

    def _format_value(self):
        sign = "+" if self._include_sign and self._value >= 0 else ""
        if self._num_decimal_places <= 0:
            return sign + str(int(round(self._value)))
        return sign + f"{self._value:.{self._num_decimal_places}f}"

    def set_value(self, value):
        self._value = float(value)
        self._text = self._format_value()
        self._text_width, self._text_height = _estimate_text(self._text, self._font_size)
        return self

    def get_value(self):
        return self._value


class Integer(DecimalNumber):
    def __init__(self, number=0, **kwargs):
        super().__init__(number=number, num_decimal_places=0, **kwargs)


class ValueTracker(Mobject):
    def __init__(self, value=0.0, **kwargs):
        super().__init__(**kwargs)
        self._value = float(value)

    def get_value(self):
        return self._value

    def set_value(self, value):
        self._value = float(value)
        return self


class Matrix(VGroup):
    def __init__(self, matrix, element_to_mobject=Text, h_buff=0.8, v_buff=0.4,
                 bracket_h_buff=0.25, bracket_v_buff=0.25, **kwargs):
        super().__init__()
        rows = [list(row) for row in matrix]
        if not rows:
            return
        cast = element_to_mobject
        elems = []
        for row in rows:
            row_objs = []
            for value in row:
                if isinstance(cast, type) and issubclass(cast, DecimalNumber):
                    obj = cast(value)
                elif isinstance(cast, type) and cast is Text:
                    obj = cast(str(value))
                elif callable(cast):
                    try:
                        obj = cast(value)
                    except Exception:
                        obj = Text(str(value))
                else:
                    obj = Text(str(value))
                if not isinstance(obj, Mobject):
                    obj = Text(str(obj))
                row_objs.append(obj)
                elems.extend(obj._leaves())
            self.add(*row_objs)
        # simple grid layout
        n_rows = len(rows)
        n_cols = max(len(row) for row in rows)
        rows_objs = []
        idx = 0
        for row in rows:
            rows_objs.append(self.submobjects[idx:idx + len(row)])
            idx += len(row)
        row_heights = [max((m.get_height() for m in r), default=0.3) for r in rows_objs]
        col_widths = [0.0] * n_cols
        for r in rows_objs:
            for j, m in enumerate(r):
                col_widths[j] = max(col_widths[j], m.get_width())
        total_h = sum(row_heights) + v_buff * max(0, n_rows - 1)
        y = total_h / 2.0
        for i, r in enumerate(rows_objs):
            h = row_heights[i]
            total_w = sum(col_widths[:len(r)]) + (len(r) - 1) * h_buff
            x = -total_w / 2.0
            for j, m in enumerate(r):
                m.move_to(Vec(x + col_widths[j] / 2.0, y - h / 2.0))
                x += col_widths[j] + h_buff
            y -= h + v_buff
        # brackets as two polylines
        l, rr, b, t = self._bbox()
        bl = l - bracket_h_buff
        br = rr + bracket_h_buff
        bt = t + bracket_v_buff
        bb = b - bracket_v_buff
        tick = max(0.08, (br - bl) * 0.08)
        left_bracket = Polyline([Vec(br + tick, bt), Vec(bl, bt), Vec(bl, bb), Vec(br + tick, bb)], color=WHITE)
        right_bracket = Polyline([Vec(bl - tick, bt), Vec(br, bt), Vec(br, bb), Vec(bl - tick, bb)], color=WHITE)
        self.add(left_bracket, right_bracket)


class IntegerMatrix(Matrix):
    def __init__(self, matrix, **kwargs):
        super().__init__(matrix, element_to_mobject=Integer, **kwargs)


class DecimalMatrix(Matrix):
    def __init__(self, matrix, **kwargs):
        super().__init__(matrix, element_to_mobject=DecimalNumber, **kwargs)


class MobjectMatrix(Matrix):
    pass


class Polyline(VMobject):
    def __init__(self, *points, color=WHITE, **kwargs):
        super().__init__(color=color, **kwargs)
        pts = [_as_vec(p) for p in points]
        self._paths = [pts] if pts else []


class TracedPath(VMobject):
    """A path that follows the point returned by ``trace_func`` over time."""

    def __init__(self, trace_func, stroke_color=WHITE, stroke_width=2.0,
                 dissipating_time=None, **kwargs):
        super().__init__(color=stroke_color, stroke_width=stroke_width, **kwargs)
        self.trace_func = trace_func
        self.dissipating_time = dissipating_time
        self._traced = []
        self._trace_time = 0.0
        self._trace_updater = lambda m, dt=0.0: self._update_trace(m, dt)
        self.add_updater(self._trace_updater)

    def _update_trace(self, mob, dt=0.0):
        dt = max(0.0, float(dt or 0.0))
        self._trace_time += dt
        try:
            point = _as_vec(self.trace_func())
        except Exception:
            return
        if not self._traced or abs(point - self._traced[-1][0]) > 1e-6:
            self._traced.append((point, self._trace_time))
        if self.dissipating_time is not None:
            cutoff = self._trace_time - max(0.0, float(self.dissipating_time))
            self._traced = [(p, t) for p, t in self._traced if t >= cutoff]
        elif len(self._traced) > 2000:
            self._traced = self._traced[-2000:]
        pts = [p for p, _ in self._traced]
        self._paths = [pts] if len(pts) >= 2 else []


# ---- graphs / axes ----


class FunctionGraph(VMobject):
    def __init__(self, function=lambda x: x, x_range=None, color=BLUE, **kwargs):
        super().__init__(color=color, **kwargs)
        if x_range is None:
            x_range = [-3.0, 3.0, 0.5]
        x_min = float(x_range[0])
        x_max = float(x_range[1])
        step = float(x_range[2]) if len(x_range) > 2 else 0.05
        if step <= 0:
            step = (x_max - x_min) / 200.0
        self._function = function
        self._x_range = [x_min, x_max]
        self._step = step
        self._paths = [self._sample_points()]

    def _sample_points(self):
        x_min, x_max = self._x_range
        n = max(2, min(400, int(abs(x_max - x_min) / max(self._step, 1e-4)) + 1))
        pts = []
        for i in range(n):
            x = x_min + (x_max - x_min) * i / (n - 1)
            try:
                y = float(self._function(x))
            except Exception:
                y = 0.0
            if math.isfinite(y):
                pts.append(Vec(x, max(-100.0, min(100.0, y))))
        return pts


class ParametricFunction(VMobject):
    def __init__(self, function, t_range=None, color=BLUE, **kwargs):
        super().__init__(color=color, **kwargs)
        if t_range is None:
            t_range = [0.0, 1.0, 0.01]
        t_min = float(t_range[0])
        t_max = float(t_range[1])
        step = float(t_range[2]) if len(t_range) > 2 else 0.01
        if step <= 0:
            step = (t_max - t_min) / 200.0
        n = max(2, min(500, int(abs(t_max - t_min) / max(step, 1e-4)) + 1))
        pts = []
        for i in range(n):
            t = t_min + (t_max - t_min) * i / (n - 1)
            try:
                pts.append(_as_vec(function(t)))
            except Exception:
                try:
                    pts.append(_as_vec(function(t)[:2]))
                except Exception:
                    pass
        self._paths = [pts] if pts else []
        self.t_range = list(t_range)


class NumberLine(VGroup):
    def __init__(self, x_range=None, length=6.0, include_numbers=False, include_tip=False, color=WHITE, **kwargs):
        super().__init__()
        if x_range is None:
            x_range = [-3.0, 3.0, 1.0]
        self._range = [float(x_range[0]), float(x_range[1])]
        step = float(x_range[2]) if len(x_range) > 2 else 1.0
        self._step = step if step > 0 else 1.0
        self._length = float(length)
        x_min, x_max = self._range
        start = Vec(-self._length / 2.0, 0.0)
        end = Vec(self._length / 2.0, 0.0)
        axis = Arrow(start, end, buff=0.0, tip_length=0.25, color=color) if include_tip else Line(start, end, buff=0.0, color=color)
        self.add(axis)
        n_ticks = max(1, int(math.floor((x_max - x_min) / self._step + 1e-9)))
        for i in range(n_ticks + 1):
            value = x_min + i * self._step
            p = self.n2p(value)
            tick = Line(Vec(p.x, -0.1), Vec(p.x, 0.1), color=color, stroke_width=2)
            self.add(tick)
            if include_numbers:
                label = DecimalNumber(value, num_decimal_places=0 if abs(step - round(step)) < 1e-9 else 1, color=color, font_size=24)
                label.next_to(tick, DOWN, buff=0.1)
                self.add(label)

    def n2p(self, number):
        x_min, x_max = self._range
        if abs(x_max - x_min) < 1e-12:
            return Vec(0.0, 0.0)
        frac = (float(number) - x_min) / (x_max - x_min)
        return Vec(-self._length / 2.0 + frac * self._length, 0.0)

    def p2n(self, point):
        p = _as_vec(point)
        x_min, x_max = self._range
        frac = (p.x + self._length / 2.0) / max(self._length, 1e-9)
        return x_min + frac * (x_max - x_min)


class Axes(VGroup):
    def __init__(self, x_range=None, y_range=None, x_length=6.0, y_length=4.0,
                 tips=True, include_numbers=False, color=WHITE, **kwargs):
        super().__init__()
        if x_range is None:
            x_range = [-3.0, 3.0, 1.0]
        if y_range is None:
            y_range = [-2.0, 2.0, 1.0]
        self.x_range = [float(x_range[0]), float(x_range[1])]
        self.y_range = [float(y_range[0]), float(y_range[1])]
        self.x_step = float(x_range[2]) if len(x_range) > 2 else 1.0
        self.y_step = float(y_range[2]) if len(y_range) > 2 else 1.0
        self.x_length = float(x_length)
        self.y_length = float(y_length)
        self._x_min, self._x_max = self.x_range
        self._y_min, self._y_max = self.y_range
        # Map ranges onto a centered box.
        self._x_lo = -self.x_length / 2.0
        self._x_hi = self.x_length / 2.0
        self._y_lo = -self.y_length / 2.0
        self._y_hi = self.y_length / 2.0
        if self._x_min <= 0 <= self._x_max:
            x0 = self.c2p(0, 0).x
        else:
            x0 = self._x_lo
        if self._y_min <= 0 <= self._y_max:
            y0 = self.c2p(0, 0).y
        else:
            y0 = self._y_lo
        x_end = Vec(self._x_hi, y0)
        x_start = Vec(self._x_lo, y0)
        y_end = Vec(x0, self._y_hi)
        y_start = Vec(x0, self._y_lo)
        if tips:
            x_axis = Arrow(x_start, x_end, buff=0.0, tip_length=0.2, color=color, stroke_width=3)
            y_axis = Arrow(y_start, y_end, buff=0.0, tip_length=0.2, color=color, stroke_width=3)
        else:
            x_axis = Line(x_start, x_end, buff=0.0, color=color, stroke_width=3)
            y_axis = Line(y_start, y_end, buff=0.0, color=color, stroke_width=3)
        self.add(x_axis, y_axis)
        if include_numbers:
            if self.x_step > 0:
                vals = []
                v = math.ceil(self._x_min / self.x_step - 1e-9) * self.x_step
                while v <= self._x_max + 1e-9:
                    vals.append(v)
                    v += self.x_step
                for v in vals[:30]:
                    p = self.c2p(v, 0)
                    label = DecimalNumber(v, num_decimal_places=0 if abs(v - round(v)) < 1e-9 else 1, color=color, font_size=22)
                    label.next_to(Vec(p.x, y0), DOWN, buff=0.12)
                    self.add(label)
            if self.y_step > 0:
                vals = []
                v = math.ceil(self._y_min / self.y_step - 1e-9) * self.y_step
                while v <= self._y_max + 1e-9:
                    vals.append(v)
                    v += self.y_step
                for v in vals[:20]:
                    p = self.c2p(0, v)
                    label = DecimalNumber(v, num_decimal_places=0 if abs(v - round(v)) < 1e-9 else 1, color=color, font_size=22)
                    label.next_to(Vec(x0, p.y), LEFT, buff=0.12)
                    self.add(label)

    def c2p(self, x, y=None):
        if y is None:
            if isinstance(x, (tuple, list, complex, Vec)):
                p = _as_vec(x)
                x, y = p.x, p.y
            else:
                raise TypeError("c2p expects x, y or a point")
        fx = (float(x) - self._x_min) / max(self._x_max - self._x_min, 1e-12)
        fy = (float(y) - self._y_min) / max(self._y_max - self._y_min, 1e-12)
        return Vec(self._x_lo + fx * self.x_length, self._y_lo + fy * self.y_length)

    def coords_to_point(self, x, y=None):
        return self.c2p(x, y)

    def p2c(self, point):
        p = _as_vec(point)
        x = self._x_min + (p.x - self._x_lo) / max(self.x_length, 1e-12) * (self._x_max - self._x_min)
        y = self._y_min + (p.y - self._y_lo) / max(self.y_length, 1e-12) * (self._y_max - self._y_min)
        return (x, y, 0.0)

    point_to_coords = p2c

    def get_graph(self, function, color=BLUE, **kwargs):
        pts = []
        for i in range(201):
            x = self._x_min + (self._x_max - self._x_min) * i / 200.0
            try:
                y = float(function(x))
            except Exception:
                continue
            if math.isfinite(y):
                pts.append(self.c2p(x, y))
        graph = VMobject(color=color, **kwargs)
        graph._paths = [pts] if pts else []
        return graph

    def plot(self, function, color=BLUE, **kwargs):
        return self.get_graph(function, color=color, **kwargs)

    def get_axis_labels(self, x_label="x", y_label="y", **kwargs):
        xl = Text(str(x_label), font_size=30)
        yl = Text(str(y_label), font_size=30)
        xl.next_to(self.c2p(self._x_max, 0), RIGHT, buff=0.2)
        yl.next_to(self.c2p(0, self._y_max), UP, buff=0.2)
        return VGroup(xl, yl)


class NumberPlane(Axes):
    def __init__(self, x_range=None, y_range=None, x_length=None, y_length=None,
                 background_line_style=None, **kwargs):
        if x_range is None:
            x_range = [-6.0, 6.0, 1.0]
        if y_range is None:
            y_range = [-4.0, 4.0, 1.0]
        if x_length is None:
            x_length = 12.0
        if y_length is None:
            y_length = 8.0
        super().__init__(x_range=x_range, y_range=y_range, x_length=x_length, y_length=y_length,
                         tips=False, color=kwargs.pop("color", WHITE), **kwargs)
        grid_color = (kwargs.get("background_line_style") or {}).get("stroke_color", BLUE_D)
        grid = VGroup()
        x_step = self.x_step if self.x_step > 0 else 1.0
        y_step = self.y_step if self.y_step > 0 else 1.0
        v = math.ceil(self._x_min / x_step - 1e-9) * x_step
        count = 0
        while v <= self._x_max + 1e-9 and count < 80:
            p1 = Vec(self.c2p(v, self._y_min).x, self._y_lo)
            p2 = Vec(self.c2p(v, self._y_max).x, self._y_hi)
            grid.add(Line(p1, p2, buff=0.0, color=grid_color, stroke_width=1.5))
            v += x_step
            count += 1
        v = math.ceil(self._y_min / y_step - 1e-9) * y_step
        count = 0
        while v <= self._y_max + 1e-9 and count < 80:
            p1 = Vec(self._x_lo, self.c2p(0, v).y)
            p2 = Vec(self._x_hi, self.c2p(0, v).y)
            grid.add(Line(p1, p2, buff=0.0, color=grid_color, stroke_width=1.5))
            v += y_step
            count += 1
        self.add(grid)


class ComplexPlane(NumberPlane):
    pass


class PolarPlane(NumberPlane):
    pass


class ThreeDAxes(Axes):
    pass


class ImplicitFunction(VMobject):
    def __init__(self, func=None, x_range=None, y_range=None, color=BLUE, **kwargs):
        super().__init__(color=color, **kwargs)
        self._paths = []


class DotCloud(VMobject):
    pass


# --------------------------------------------------------------------------- morphing


def _copy_payload(dst, src):
    dst._paths = copy.deepcopy(src._paths)
    dst._text = src._text
    dst._tex = src._tex
    dst._font_size = src._font_size
    dst._text_width = src._text_width
    dst._text_height = src._text_height
    dst._text_center = src._text_center
    dst._rotation = src._rotation
    if hasattr(src, "_start_point"):
        dst._start_point = src._start_point
    if hasattr(src, "_end_point"):
        dst._end_point = src._end_point


def _copy_leaf_fields(dst, src):
    for key, value in src.__dict__.items():
        if key == "submobjects":
            continue
        setattr(dst, key, copy.deepcopy(value))
    dst._paths = copy.deepcopy(src._paths)


def _copy_into(dst, src):
    # Preserve identities where possible (important for variables holding children).
    dst._paths = copy.deepcopy(src._paths)
    dst._text = src._text
    dst._tex = src._tex
    dst._font_size = src._font_size
    dst._text_width = src._text_width
    dst._text_height = src._text_height
    dst._text_center = src._text_center
    dst._rotation = src._rotation
    dst._stroke_color = src._stroke_color
    dst._stroke_opacity = src._stroke_opacity
    dst._stroke_width = src._stroke_width
    dst._fill_color = src._fill_color
    dst._fill_opacity = src._fill_opacity
    dst._opacity = src._opacity
    dst._draw_progress = src._draw_progress
    dst._z_index = src._z_index
    dst._dashed = src._dashed
    dst._dash_length = src._dash_length
    dst._dash_gap = src._dash_gap
    dst._value = copy.deepcopy(getattr(src, "_value", None))
    if hasattr(src, "_start_point"):
        dst._start_point = copy.deepcopy(src._start_point)
    if hasattr(src, "_end_point"):
        dst._end_point = copy.deepcopy(src._end_point)
    if len(dst.submobjects) == len(src.submobjects):
        for d, s in zip(dst.submobjects, src.submobjects):
            _copy_into(d, s)
    else:
        dst.submobjects = copy.deepcopy(src.submobjects)


def _sample_paths(paths, n=64):
    points = []
    for path in paths:
        if not path:
            continue
        points.extend(path)
    if not points:
        return []
    if len(points) == 1:
        return [points[0]] * n
    lengths = [abs(points[i + 1] - points[i]) for i in range(len(points) - 1)]
    total = sum(lengths)
    if total <= 1e-12:
        return [points[0]] * n
    out = []
    for k in range(n):
        target = total * k / max(1, n - 1)
        acc = 0.0
        placed = False
        for i, seg in enumerate(lengths):
            if acc + seg >= target and seg > 0:
                f = (target - acc) / seg
                out.append(points[i] + (points[i + 1] - points[i]) * f)
                placed = True
                break
            acc += seg
        if not placed:
            out.append(points[-1])
    return out


def _morph_paths(pa, pb, t):
    if t <= 0.0:
        return copy.deepcopy(pa)
    if t >= 1.0:
        return copy.deepcopy(pb)
    if not pa and not pb:
        return []
    if not pa:
        return copy.deepcopy(pb)
    if not pb:
        return copy.deepcopy(pa)
    if len(pa) == len(pb) and all(len(a) == len(b) for a, b in zip(pa, pb)):
        return [[_lerp_vec(a, b, t) for a, b in zip(pa_i, pb_i)] for pa_i, pb_i in zip(pa, pb)]
    sa = _sample_paths(pa, 64)
    sb = _sample_paths(pb, 64)
    if not sa or not sb:
        return copy.deepcopy(pa if t < 0.5 else pb)
    return [[_lerp_vec(a, b, t) for a, b in zip(sa, sb)]]


def _morph_into(dst, a, b, t):
    t = max(0.0, min(1.0, float(t)))
    a_own = bool(a._paths) or a._text is not None
    b_own = bool(b._paths) or b._text is not None
    d_own = bool(dst._paths) or dst._text is not None
    if a_own and b_own and d_own:
        if a._text is not None and b._text is not None:
            dst._text = a._text if t < 0.5 or a._text == b._text else b._text
            dst._tex = a._tex if t < 0.5 else b._tex
            dst._paths = []
            dst._font_size = _lerp(a._font_size, b._font_size, t)
            dst._text_width = _lerp(a._text_width, b._text_width, t)
            dst._text_height = _lerp(a._text_height, b._text_height, t)
            dst._text_center = _lerp_vec(a._text_center, b._text_center, t)
            dst._rotation = _lerp(a._rotation, b._rotation, t)
        elif a._text is None and b._text is None:
            dst._paths = _morph_paths(a._paths, b._paths, t)
            dst._text = None
            dst._tex = False
            dst._rotation = _lerp(a._rotation, b._rotation, t)
        else:
            src = b if t >= 0.5 else a
            _copy_payload(dst, src)
    elif a_own or b_own:
        src = b if t >= 0.5 else a
        _copy_payload(dst, src)
    else:
        dst._paths = []
        dst._text = None

    # Style interpolation
    dst._stroke_color = _mix_color(a._stroke_color, b._stroke_color, t)
    dst._fill_color = _mix_color(a._fill_color, b._fill_color, t)
    dst._stroke_opacity = _lerp(a._stroke_opacity, b._stroke_opacity, t)
    dst._fill_opacity = _lerp(a._fill_opacity, b._fill_opacity, t)
    dst._stroke_width = _lerp(a._stroke_width, b._stroke_width, t)
    dst._opacity = _lerp(a._opacity, b._opacity, t)
    dst._draw_progress = _lerp(a._draw_progress, b._draw_progress, t)
    dst._z_index = _lerp(a._z_index, b._z_index, t)
    dst._dashed = a._dashed if t < 0.5 else b._dashed
    dst._dash_length = _lerp(a._dash_length, b._dash_length, t)
    dst._dash_gap = _lerp(a._dash_gap, b._dash_gap, t)
    av = getattr(a, "_value", None)
    bv = getattr(b, "_value", None)
    if isinstance(av, (int, float)) and isinstance(bv, (int, float)):
        dst._value = _lerp(float(av), float(bv), t)

    if a.submobjects or b.submobjects or dst.submobjects:
        if len(a.submobjects) == len(b.submobjects) == len(dst.submobjects):
            for d, ca, cb in zip(dst.submobjects, a.submobjects, b.submobjects):
                _morph_into(d, ca, cb, t)
        else:
            src = b if t >= 0.5 else a
            dst.submobjects = copy.deepcopy(src.submobjects)


# --------------------------------------------------------------------------- animations


class Animation:
    def __init__(self, mobject=None, run_time=1.0, rate_func=None, **kwargs):
        self.mobject = mobject
        self.run_time = float(kwargs.get("run_time", run_time) or 1.0)
        self.rate_func = rate_func or smooth
        self._start = None
        self._end = None

    def begin(self):
        if self.mobject is not None:
            self._start = self.mobject.copy()
            self._end = self.mobject.copy()
            self._configure()
        self._finished = False
        return self

    def _configure(self):
        pass

    def interpolate(self, alpha):
        if self.mobject is None or self._start is None or self._end is None:
            return
        t = self.rate_func(max(0.0, min(1.0, float(alpha))))
        _morph_into(self.mobject, self._start, self._end, t)

    def finish(self):
        if self.mobject is not None and self._start is not None and self._end is not None:
            _copy_into(self.mobject, self._end)
        self._finished = True
        return self

    def _mobjects(self):
        return [self.mobject] if self.mobject is not None else []


def _set_field(obj, field, value):
    setattr(obj, field, value)
    for child in obj.submobjects:
        _set_field(child, field, value)


class Create(Animation):
    def _configure(self):
        _set_field(self._start, "_draw_progress", 0.0)


class DrawBorderThenFill(Create):
    pass


class Write(Create):
    pass


class FadeIn(Animation):
    def __init__(self, mobject, shift=ORIGIN, target_position=ORIGIN, scale=1.0, **kwargs):
        super().__init__(mobject, **kwargs)
        self.shift_vector = _as_vec(shift)
        self.target_position = _as_vec(target_position)
        self.scale_factor = float(scale)

    def _configure(self):
        _set_field(self._start, "_opacity", 0.0)
        if abs(self.shift_vector.x) > 1e-12 or abs(self.shift_vector.y) > 1e-12:
            self._start.shift(-self.shift_vector)
        if self.scale_factor != 1.0:
            self._start.scale(self.scale_factor)


class FadeOut(Animation):
    def __init__(self, mobject, shift=ORIGIN, target_position=ORIGIN, scale=1.0, **kwargs):
        super().__init__(mobject, **kwargs)
        self.shift_vector = _as_vec(shift)
        self.target_position = _as_vec(target_position)
        self.scale_factor = float(scale)

    def _configure(self):
        _set_field(self._end, "_opacity", 0.0)
        if abs(self.shift_vector.x) > 1e-12 or abs(self.shift_vector.y) > 1e-12:
            self._end.shift(self.shift_vector)
        if self.scale_factor != 1.0:
            self._end.scale(self.scale_factor)


class Uncreate(Create):
    def _configure(self):
        _set_field(self._end, "_draw_progress", 0.0)


class Transform(Animation):
    def __init__(self, mobject, target_mobject, **kwargs):
        super().__init__(mobject, **kwargs)
        self.target_mobject = target_mobject

    def begin(self):
        self._start = self.mobject.copy()
        self._end = self.target_mobject.copy()
        self._finished = False
        return self


class ReplacementTransform(Transform):
    pass


class FadeTransform(Transform):
    pass


class TransformFromCopy(Transform):
    def begin(self):
        self._start = self.mobject.copy()
        self._end = self.target_mobject.copy()
        self._finished = False
        return self


class Rotate(Animation):
    def __init__(self, mobject, angle, axis=OUT, about_point=None, **kwargs):
        super().__init__(mobject, **kwargs)
        self.angle = float(angle)
        self.axis = axis
        self.about_point = about_point

    def _configure(self):
        self._end.rotate(self.angle, axis=self.axis, about_point=self.about_point)


class GrowFromCenter(Animation):
    def _configure(self):
        center = self.mobject.get_center()
        self._start.scale(0.001, about_point=center)


class GrowFromEdge(Animation):
    def __init__(self, mobject, edge=LEFT, **kwargs):
        super().__init__(mobject, **kwargs)
        self.edge = edge

    def _configure(self):
        anchor = self.mobject.get_critical_point(self.edge)
        self._start.scale(0.001, about_point=anchor)


class GrowArrow(GrowFromEdge):
    def __init__(self, mobject, **kwargs):
        super().__init__(mobject, edge=LEFT, **kwargs)


class ShrinkToCenter(Animation):
    def _configure(self):
        center = self.mobject.get_center()
        self._end.scale(0.001, about_point=center)


class SpinInFromNothing(Animation):
    def _configure(self):
        center = self.mobject.get_center()
        self._start.scale(0.001, about_point=center)
        self._start.rotate(-TAU, about_point=center)


class ScaleInPlace(Animation):
    def __init__(self, mobject, scale_factor=1.0, **kwargs):
        super().__init__(mobject, **kwargs)
        self.scale_factor = float(scale_factor)

    def _configure(self):
        self._end.scale(self.scale_factor)


class MoveAlongPath(Animation):
    def __init__(self, mobject, path, **kwargs):
        super().__init__(mobject, **kwargs)
        self.path = path
        self._start_center = None

    def begin(self):
        self._start = self.mobject.copy()
        self._start_center = self.mobject.get_center()
        self._path_start = self.path.point_from_proportion(0.0)
        self._finished = False
        return self

    def interpolate(self, alpha):
        t = self.rate_func(max(0.0, min(1.0, float(alpha))))
        if self._start is None:
            return
        _copy_into(self.mobject, self._start)
        p = self.path.point_from_proportion(t)
        self.mobject.shift(p - self._path_start)

    def finish(self):
        self.interpolate(1.0)
        self._finished = True
        return self


class ApplyMethod(Animation):
    def __init__(self, mobject, method, *args, **kwargs):
        run_time = kwargs.pop("run_time", 1.0)
        rate_func = kwargs.pop("rate_func", None)
        super().__init__(mobject, run_time=run_time, rate_func=rate_func)
        self.method = method
        self.args = args
        self.kwargs = kwargs

    def _configure(self):
        name = getattr(self.method, "__name__", None)
        if name and hasattr(self._end, name):
            getattr(self._end, name)(*self.args, **self.kwargs)
        else:
            self._end = self.mobject.copy()
            try:
                self.method(self._end)
            except Exception:
                pass


class ApplyFunction(Animation):
    def __init__(self, mobject, function, **kwargs):
        super().__init__(mobject, **kwargs)
        self.function = function

    def _configure(self):
        try:
            result = self.function(self._end)
            if isinstance(result, Mobject):
                self._end = result
        except Exception:
            try:
                self._end.apply_function(self.function)
            except Exception:
                pass


class UpdateFromAlphaFunc(Animation):
    def __init__(self, mobject, update_function, **kwargs):
        super().__init__(mobject, **kwargs)
        self.update_function = update_function

    def begin(self):
        self._start = self.mobject.copy()
        self._end = self.mobject.copy()
        self._finished = False
        return self

    def interpolate(self, alpha):
        if self.mobject is None:
            return
        t = max(0.0, min(1.0, float(alpha)))
        try:
            self.update_function(self.mobject, t)
        except Exception:
            pass

    def finish(self):
        self.interpolate(1.0)
        self._finished = True
        return self


class Indicate(Animation):
    def __init__(self, mobject, scale_factor=1.1, color=YELLOW, **kwargs):
        super().__init__(mobject, **kwargs)
        self.scale_factor = float(scale_factor)
        self.color = color
        self._center = None

    def begin(self):
        self._start = self.mobject.copy()
        self._center = self.mobject.get_center()
        self._finished = False
        return self

    def interpolate(self, alpha):
        t = self.rate_func(max(0.0, min(1.0, float(alpha))))
        if self._start is None:
            return
        _copy_into(self.mobject, self._start)
        bump = math.sin(PI * t)
        factor = 1.0 + (self.scale_factor - 1.0) * bump
        self.mobject.scale(factor, about_point=self._center)
        if bump > 0:
            self.mobject.set_color(_mix_color(self._start._stroke_color, self.color, 0.55 * bump))

    def finish(self):
        if self._start is not None:
            _copy_into(self.mobject, self._start)
        self._finished = True
        return self


class Flash(Indicate):
    def __init__(self, mobject, **kwargs):
        kwargs.setdefault("scale_factor", 1.2)
        kwargs.setdefault("color", WHITE)
        super().__init__(mobject, **kwargs)


class Circumscribe(Indicate):
    def __init__(self, mobject, **kwargs):
        kwargs.setdefault("scale_factor", 1.08)
        kwargs.setdefault("color", YELLOW)
        super().__init__(mobject, **kwargs)


class FocusOn(Indicate):
    def __init__(self, mobject, **kwargs):
        kwargs.setdefault("scale_factor", 1.15)
        super().__init__(mobject, **kwargs)


class Wiggle(Animation):
    def __init__(self, mobject, scale_factor=1.1, rotation_angle=PI / 16.0, **kwargs):
        super().__init__(mobject, **kwargs)
        self.scale_factor = float(scale_factor)
        self.rotation_angle = float(rotation_angle)

    def begin(self):
        self._start = self.mobject.copy()
        self._center = self.mobject.get_center()
        self._finished = False
        return self

    def interpolate(self, alpha):
        t = self.rate_func(max(0.0, min(1.0, float(alpha))))
        if self._start is None:
            return
        _copy_into(self.mobject, self._start)
        bump = math.sin(PI * t)
        self.mobject.scale(1.0 + (self.scale_factor - 1.0) * bump, about_point=self._center)
        self.mobject.rotate(self.rotation_angle * math.sin(4 * PI * t), about_point=self._center)

    def finish(self):
        if self._start is not None:
            _copy_into(self.mobject, self._start)
        self._finished = True
        return self


class Wait(Animation):
    def __init__(self, run_time=1.0, **kwargs):
        super().__init__(None, run_time=run_time, **kwargs)

    def begin(self):
        self._finished = False
        return self

    def interpolate(self, alpha):
        pass

    def finish(self):
        self._finished = True
        return self


class AnimationGroup(Animation):
    def __init__(self, *animations, run_time=None, **kwargs):
        super().__init__(None, run_time=run_time if run_time is not None else max((getattr(a, "run_time", 1.0) for a in animations), default=1.0), **kwargs)
        self.animations = list(animations)
        if run_time is not None:
            for a in self.animations:
                try:
                    a.run_time = float(run_time)
                except Exception:
                    pass

    def begin(self):
        for a in self.animations:
            a.begin()
        self._finished = False
        return self

    def interpolate(self, alpha):
        for a in self.animations:
            dur = max(float(getattr(a, "run_time", 1.0)), 1e-9)
            local = min(1.0, float(alpha) * float(self.run_time) / dur) if self.run_time > 0 else 1.0
            a.interpolate(local)

    def finish(self):
        for a in self.animations:
            a.finish()
        self._finished = True
        return self

    def _mobjects(self):
        out = []
        for a in self.animations:
            out.extend(a._mobjects())
        return out


class LaggedStart(Animation):
    def __init__(self, *animations, lag_ratio=0.05, run_time=None, **kwargs):
        animations = list(animations)
        if len(animations) == 1 and isinstance(animations[0], (list, tuple)):
            animations = list(animations[0])
        self.animations = animations
        self.lag_ratio = float(lag_ratio)
        child_max = max((float(getattr(a, "run_time", 1.0)) for a in animations), default=1.0)
        if run_time is not None:
            total = float(run_time)
        else:
            total = child_max + max(0, len(animations) - 1) * self.lag_ratio * child_max
            total = max(child_max, total)
            if animations and self.lag_ratio > 0:
                # normalise so the full timeline fills run_time if not specified
                total = child_max * (1.0 + max(0, len(animations) - 1) * self.lag_ratio)
        for a in animations:
            if run_time is not None:
                try:
                    a.run_time = min(float(getattr(a, "run_time", child_max)), total)
                except Exception:
                    pass
        super().__init__(None, run_time=total, **kwargs)

    def begin(self):
        for a in self.animations:
            a.begin()
        self._finished = False
        return self

    def interpolate(self, alpha):
        total = max(float(self.run_time), 1e-9)
        now = max(0.0, min(1.0, float(alpha))) * total
        n = len(self.animations)
        if n == 0:
            return
        child_run = max(float(getattr(self.animations[0], "run_time", total)), 1e-9)
        span = max(0.0, total - child_run)
        for i, a in enumerate(self.animations):
            start = (span * i / max(1, n - 1)) if n > 1 else 0.0
            dur = max(float(getattr(a, "run_time", child_run)), 1e-9)
            local = max(0.0, min(1.0, (now - start) / dur))
            a.interpolate(local)

    def finish(self):
        for a in self.animations:
            a.finish()
        self._finished = True
        return self

    def _mobjects(self):
        out = []
        for a in self.animations:
            out.extend(a._mobjects())
        return out


class LaggedStartMap(LaggedStart):
    def __init__(self, animation_class, mobjects, *args, **kwargs):
        inner_kwargs = {k: v for k, v in kwargs.items() if k not in ("run_time", "lag_ratio", "rate_func")}
        anims = [animation_class(m, *args, **inner_kwargs) for m in mobjects]
        super().__init__(*anims, **kwargs)


class Succession(Animation):
    def __init__(self, *animations, **kwargs):
        animations = list(animations)
        if len(animations) == 1 and isinstance(animations[0], (list, tuple)):
            animations = list(animations[0])
        self.animations = animations
        total = sum(float(getattr(a, "run_time", 1.0)) for a in animations)
        super().__init__(None, run_time=kwargs.pop("run_time", total) or total, **kwargs)
        self._active_index = -1

    def begin(self):
        self._active_index = -1
        self._finished = False
        if self.animations:
            self._activate(0)
        return self

    def _activate(self, index):
        if index < 0 or index >= len(self.animations):
            return
        self._active_index = index
        self.animations[index].begin()

    def interpolate(self, alpha):
        if not self.animations:
            return
        total = max(sum(max(float(getattr(a, "run_time", 1.0)), 1e-9) for a in self.animations), 1e-9)
        now = max(0.0, min(1.0, float(alpha))) * total
        acc = 0.0
        for i, a in enumerate(self.animations):
            dur = max(float(getattr(a, "run_time", 1.0)), 1e-9)
            if now >= acc + dur - 1e-9 and i < len(self.animations) - 1:
                if self._active_index < i:
                    self._activate(i)
                a.interpolate(1.0)
                a.finish()
                acc += dur
                continue
            if now < acc - 1e-9:
                break
            if self._active_index < i:
                self._activate(i)
            local = max(0.0, min(1.0, (now - acc) / dur))
            a.interpolate(local)
            if local >= 1.0:
                a.finish()
            acc += dur
            break

    def finish(self):
        for a in self.animations:
            if self._active_index < 0:
                a.begin()
            a.finish()
        self._active_index = max(0, len(self.animations) - 1)
        self._finished = True
        return self

    def _mobjects(self):
        out = []
        for a in self.animations:
            out.extend(a._mobjects())
        return out


class _AnimateProxy:
    def __init__(self, mobject, calls=None, run_time=None, rate_func=None):
        self.mobject = mobject
        self.calls = list(calls or [])
        self._run_time = run_time
        self._rate_func = rate_func

    def __call__(self, **kwargs):
        return _AnimateProxy(
            self.mobject,
            self.calls,
            run_time=kwargs.get("run_time", self._run_time),
            rate_func=kwargs.get("rate_func", self._rate_func),
        )

    def __getattr__(self, name):
        def method(*args, **kwargs):
            self.calls.append((name, args, kwargs))
            return self
        return method

    def __repr__(self):
        return f"AnimateProxy({self.mobject!r}, {self.calls!r})"

    def _build(self, run_time=None, rate_func=None):
        return _MethodAnimation(
            self.mobject,
            self.calls,
            run_time=self._run_time if self._run_time is not None else (run_time if run_time is not None else 1.0),
            rate_func=self._rate_func if self._rate_func is not None else rate_func,
        )


class _MethodAnimation(Animation):
    def __init__(self, mobject, calls, run_time=1.0, rate_func=None):
        super().__init__(mobject, run_time=run_time, rate_func=rate_func)
        self.calls = calls

    def _configure(self):
        for name, args, kwargs in self.calls:
            try:
                method = getattr(self._end, name)
                method(*args, **kwargs)
            except Exception:
                pass


def always_redraw(function):
    mob = function()
    if not isinstance(mob, Mobject):
        mob = VGroup()
    # Keep the function attached; Scene.update_mobjects refreshes it per frame.
    def _update(m, dt):
        try:
            fresh = function()
            if isinstance(fresh, Mobject):
                _copy_into(m, fresh)
        except Exception:
            pass
    mob.add_updater(_update)
    return mob


def always_update(function):
    return function


# --------------------------------------------------------------------------- rendering


def _scene_background(scene):
    try:
        if hasattr(scene, "camera") and getattr(scene.camera, "background_color", None) is not None:
            return _as_color(scene.camera.background_color)
    except Exception:
        pass
    return _as_color(getattr(config, "background_color", BLACK))


def _trim_path(points, progress):
    if not points:
        return []
    if progress >= 0.9999:
        return list(points)
    if progress <= 0.0001:
        return []
    total = 0.0
    segs = []
    for i in range(len(points) - 1):
        seg = abs(points[i + 1] - points[i])
        segs.append(seg)
        total += seg
    if total <= 1e-12:
        return [points[0]]
    target = total * max(0.0, min(1.0, progress))
    out = [points[0]]
    acc = 0.0
    for i, seg in enumerate(segs):
        a, b = points[i], points[i + 1]
        if acc + seg <= target or seg <= 1e-12:
            out.append(b)
            acc += seg
        else:
            f = (target - acc) / seg
            out.append(a + (b - a) * f)
            break
    return out


def _visible_leaves(scene):
    leaves = []
    for root in scene.mobjects:
        leaves.extend(root._leaves())
    leaves.sort(key=lambda leaf: float(getattr(leaf, "_z_index", 0.0)))
    return leaves


def _render_png_mpl(scene, width, height):
    from matplotlib.figure import Figure
    from matplotlib.backends.backend_agg import FigureCanvasAgg
    from matplotlib.patches import Polygon as MplPolygon
    fw = float(getattr(config, "frame_width", 14.222222))
    fh = float(getattr(config, "frame_height", 8.0))
    fig = Figure(figsize=(width / 100.0, height / 100.0), dpi=100, facecolor=_scene_background(scene).to_hex())
    canvas = FigureCanvasAgg(fig)
    ax = fig.add_axes([0.0, 0.0, 1.0, 1.0])
    ax.set_xlim(-fw / 2.0, fw / 2.0)
    ax.set_ylim(-fh / 2.0, fh / 2.0)
    ax.set_aspect("equal", adjustable="box")
    ax.axis("off")
    ax.set_facecolor(_scene_background(scene).to_hex())
    for leaf in _visible_leaves(scene):
        opacity = max(0.0, min(1.0, float(getattr(leaf, "_opacity", 1.0))))
        if opacity <= 0.001:
            continue
        progress = max(0.0, min(1.0, float(getattr(leaf, "_draw_progress", 1.0))))
        z = float(getattr(leaf, "_z_index", 0.0))
        if leaf._text is not None:
            fill_op = max(0.0, min(1.0, float(leaf._fill_opacity)))
            if fill_op * opacity <= 0.001:
                continue
            color = leaf._fill_color if leaf._fill_opacity > 0 else leaf._stroke_color
            alpha = opacity * fill_op
            raw = str(leaf._text)
            if leaf._tex:
                text = raw
                if not (text.startswith("$") and text.endswith("$")):
                    text = "$" + text + "$"
                render_text = text
            else:
                render_text = raw.replace("$", r"\$")
            font_px = max(1.0, float(leaf._font_size) * height / 1080.0 * 1.45)
            fontsize = font_px * 72.0 / 100.0
            try:
                ax.text(
                    leaf._text_center.x, leaf._text_center.y, render_text,
                    color=color.to_rgb(), alpha=alpha, fontsize=fontsize,
                    ha="center", va="center", rotation=math.degrees(float(getattr(leaf, "_rotation", 0.0))),
                    zorder=z + 1,
                )
            except Exception:
                try:
                    ax.text(
                        leaf._text_center.x, leaf._text_center.y, raw,
                        color=color.to_rgb(), alpha=alpha, fontsize=fontsize,
                        ha="center", va="center", rotation=math.degrees(float(getattr(leaf, "_rotation", 0.0))),
                        zorder=z + 1,
                    )
                except Exception:
                    pass
            continue
        if not leaf._paths:
            continue
        fill_op = max(0.0, min(1.0, float(leaf._fill_opacity))) * opacity
        stroke_op = max(0.0, min(1.0, float(leaf._stroke_opacity))) * opacity
        if progress >= 0.9999 and fill_op > 0.001:
            for path in leaf._paths:
                if len(path) >= 3:
                    pts = [(p.x, p.y) for p in path[:-1]] if abs(path[0] - path[-1]) < 1e-9 else [(p.x, p.y) for p in path]
                    if len(pts) >= 3:
                        patch = MplPolygon(pts, closed=True, facecolor=leaf._fill_color.to_rgb(), edgecolor="none", alpha=fill_op, zorder=z)
                        ax.add_patch(patch)
        if stroke_op > 0.001 and float(leaf._stroke_width) > 0.0:
            lw = max(0.4, float(leaf._stroke_width) * height / 540.0 * 0.85)
            for path in leaf._paths:
                pts = _trim_path(path, progress)
                if len(pts) < 2:
                    continue
                xs = [p.x for p in pts]
                ys = [p.y for p in pts]
                kwargs = dict(color=leaf._stroke_color.to_rgb(), alpha=stroke_op, linewidth=lw,
                              solid_capstyle="round", solid_joinstyle="round", zorder=z)
                if leaf._dashed:
                    dash = max(0.5, float(leaf._dash_length) * height / fh * 0.72)
                    gap = max(0.5, float(leaf._dash_gap) * height / fh * 0.72)
                    kwargs["linestyle"] = (0, (dash, gap))
                try:
                    ax.plot(xs, ys, **kwargs)
                except Exception:
                    pass
    buf = io.BytesIO()
    canvas.draw()
    canvas.print_png(buf)
    return buf.getvalue()


def _render_png_pil(scene, width, height):
    from PIL import Image, ImageDraw, ImageFont
    fw = float(getattr(config, "frame_width", 14.222222))
    fh = float(getattr(config, "frame_height", 8.0))
    bg = _scene_background(scene).to_rgb()
    img = Image.new("RGB", (width, height), tuple(int(round(c * 255)) for c in bg))
    draw = ImageDraw.Draw(img, "RGBA")
    sx = width / fw
    sy = height / fh

    def px(p):
        return ((p.x + fw / 2.0) * sx, (fh / 2.0 - p.y) * sy)

    for leaf in _visible_leaves(scene):
        opacity = max(0.0, min(1.0, float(getattr(leaf, "_opacity", 1.0))))
        if opacity <= 0.001:
            continue
        progress = max(0.0, min(1.0, float(getattr(leaf, "_draw_progress", 1.0))))
        if leaf._text is not None:
            fill_op = max(0.0, min(1.0, float(leaf._fill_opacity))) * opacity
            if fill_op <= 0.001:
                continue
            color = leaf._fill_color if leaf._fill_opacity > 0 else leaf._stroke_color
            rgba = tuple(int(round(c * 255)) for c in color.to_rgb()) + (int(round(fill_op * 255)),)
            x, y = px(leaf._text_center)
            size = max(8, int(float(leaf._font_size) * height / 1080.0 * 1.5))
            try:
                font = ImageFont.truetype("DejaVuSans.ttf", size)
            except Exception:
                try:
                    font = ImageFont.load_default(size=size)
                except Exception:
                    font = ImageFont.load_default()
            text = str(leaf._text)
            if leaf._tex:
                text = re.sub(r"\\[A-Za-z]+|[{}]", "", text)
            try:
                draw.text((x, y), text, fill=rgba, font=font, anchor="mm")
            except Exception:
                draw.text((x, y), text, fill=rgba)
            continue
        fill_op = max(0.0, min(1.0, float(leaf._fill_opacity))) * opacity
        stroke_op = max(0.0, min(1.0, float(leaf._stroke_opacity))) * opacity
        if not leaf._paths:
            continue
        if progress >= 0.9999 and fill_op > 0.001:
            for path in leaf._paths:
                if len(path) >= 3:
                    pts = [px(p) for p in path]
                    rgba = tuple(int(round(c * 255)) for c in leaf._fill_color.to_rgb()) + (int(round(fill_op * 255)),)
                    draw.polygon(pts, fill=rgba)
        if stroke_op > 0.001 and float(leaf._stroke_width) > 0.0:
            wd = max(1, int(round(float(leaf._stroke_width) * height / 540.0 * 0.85)))
            rgba = tuple(int(round(c * 255)) for c in leaf._stroke_color.to_rgb()) + (int(round(stroke_op * 255)),)
            for path in leaf._paths:
                pts = [px(p) for p in _trim_path(path, progress)]
                if len(pts) >= 2:
                    try:
                        draw.line(pts, fill=rgba, width=wd, joint="curve")
                    except Exception:
                        draw.line(pts, fill=rgba, width=wd)
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return buf.getvalue()


def _render_png_bytes(scene, width=None, height=None):
    width = int(width or getattr(config, "pixel_width", 960) or 960)
    height = int(height or getattr(config, "pixel_height", 540) or 540)
    width = max(16, min(1920, width))
    height = max(16, min(1920, height))
    try:
        return _render_png_mpl(scene, width, height)
    except Exception:
        pass
    try:
        return _render_png_pil(scene, width, height)
    except Exception:
        return None


def _write_svg(scene, filename):
    fw = float(getattr(config, "frame_width", 14.222222))
    fh = float(getattr(config, "frame_height", 8.0))
    width = int(getattr(config, "pixel_width", 960) or 960)
    height = int(getattr(config, "pixel_height", 540) or 540)
    bg = _scene_background(scene).to_hex()
    parts = [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">',
        f'<rect width="{width}" height="{height}" fill="{bg}"/>',
    ]

    def sx(p):
        return (p.x + fw / 2.0) / fw * width

    def sy(p):
        return (fh / 2.0 - p.y) / fh * height

    for leaf in _visible_leaves(scene):
        opacity = max(0.0, min(1.0, float(getattr(leaf, "_opacity", 1.0))))
        if opacity <= 0.001:
            continue
        progress = max(0.0, min(1.0, float(getattr(leaf, "_draw_progress", 1.0))))
        if leaf._text is not None:
            fill_op = max(0.0, min(1.0, float(leaf._fill_opacity))) * opacity
            if fill_op <= 0.001:
                continue
            color = (leaf._fill_color if leaf._fill_opacity > 0 else leaf._stroke_color).to_hex()
            size = max(8.0, float(leaf._font_size) * height / 1080.0 * 1.45)
            text = re.sub(r"\\[A-Za-z]+|[{}]", "", str(leaf._text)) if leaf._tex else str(leaf._text)
            text = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            parts.append(
                f'<text x="{sx(leaf._text_center):.2f}" y="{sy(leaf._text_center):.2f}" '
                f'fill="{color}" fill-opacity="{fill_op:.3f}" font-size="{size:.2f}" '
                f'font-family="sans-serif" text-anchor="middle" dominant-baseline="middle">{text}</text>'
            )
            continue
        fill_op = max(0.0, min(1.0, float(leaf._fill_opacity))) * opacity
        stroke_op = max(0.0, min(1.0, float(leaf._stroke_opacity))) * opacity
        if not leaf._paths:
            continue
        if progress >= 0.9999 and fill_op > 0.001:
            for loop_path in leaf._paths:
                if len(loop_path) >= 3:
                    pts = " ".join(f"{sx(p):.2f},{sy(p):.2f}" for p in loop_path)
                    parts.append(f'<polygon points="{pts}" fill="{leaf._fill_color.to_hex()}" fill-opacity="{fill_op:.3f}"/>')
        if stroke_op > 0.001 and float(leaf._stroke_width) > 0.0:
            wd = max(0.4, float(leaf._stroke_width) * height / 540.0 * 0.85)
            for loop_path in leaf._paths:
                pts = _trim_path(loop_path, progress)
                if len(pts) >= 2:
                    s = " ".join(f"{sx(p):.2f},{sy(p):.2f}" for p in pts)
                    parts.append(
                        f'<polyline points="{s}" fill="none" stroke="{leaf._stroke_color.to_hex()}" '
                        f'stroke-opacity="{stroke_op:.3f}" stroke-width="{wd:.2f}" '
                        f'stroke-linecap="round" stroke-linejoin="round"/>'
                    )
    parts.append("</svg>")
    with open(filename, "w", encoding="utf-8") as f:
        f.write("\n".join(parts))


# --------------------------------------------------------------------------- camera and scene


class Camera:
    def __init__(self, scene, background_color=None):
        self.scene = scene
        self.background_color = background_color if background_color is not None else _scene_background(scene)
        self.frame = None

    def set_background_color(self, color):
        self.background_color = _as_color(color)
        return self


class Scene:
    def __init__(self, **kwargs):
        self.mobjects = []
        self.camera = Camera(self, background_color=kwargs.get("background_color", getattr(config, "background_color", BLACK)))
        self._frames = []
        self._last_png = None
        self._rendering = False
        self._constructed = False
        self._time = 0.0
        self._max_frames = 160
        self.movie_path = None
        self.last_frame_path = None
        self.output_path = None
        if "camera_class" in kwargs:
            try:
                self.camera = kwargs["camera_class"](self)
            except Exception:
                pass

    # ---- scene content ----

    def add(self, *mobjects):
        for mob in mobjects:
            if mob is not None and mob not in self.mobjects:
                self.mobjects.append(mob)
        return self

    def remove(self, *mobjects):
        for mob in mobjects:
            if mob in self.mobjects:
                self.mobjects.remove(mob)
        return self

    def clear(self):
        self.mobjects.clear()
        return self

    def get_mobjects(self):
        return self.mobjects

    def get_top_level_mobjects(self):
        return self.mobjects

    def update_mobjects(self, dt=0.0):
        for root in list(self.mobjects):
            for obj in list(root._subtree_all()):
                for fn, call_with_time in list(getattr(obj, "_updaters", [])):
                    try:
                        if call_with_time:
                            fn(obj, dt)
                        else:
                            fn(obj)
                    except Exception:
                        pass

    # ---- animations ----

    def wait(self, duration=1.0, stop_condition=None, **kwargs):
        self._time += float(duration or 0.0)
        if self._rendering and not self._frames:
            self._record_frame()
        return self

    def play(self, *animations, **kwargs):
        run_time = kwargs.get("run_time")
        rate_func = kwargs.get("rate_func")
        prepared = []
        for anim in animations:
            if isinstance(anim, _AnimateProxy):
                anim = anim._build(run_time=run_time, rate_func=rate_func)
            elif isinstance(anim, Animation):
                if run_time is not None and not isinstance(anim, (AnimationGroup, LaggedStart, Succession)):
                    anim.run_time = float(run_time)
                if rate_func is not None and not isinstance(anim, (AnimationGroup, LaggedStart, Succession)):
                    anim.rate_func = rate_func
            else:
                continue
            prepared.append(anim)
        if not prepared:
            if run_time is None:
                run_time = kwargs.get("seconds", 1.0)
            return self.wait(run_time or 1.0)
        # Animated mobjects are added automatically (Manim behaviour).
        for anim in prepared:
            for mob in anim._mobjects():
                if mob is not None and mob not in self.mobjects:
                    self.mobjects.append(mob)
                if isinstance(anim, ReplacementTransform) and anim.target_mobject in self.mobjects:
                    self.mobjects.remove(anim.target_mobject)
        if not self._rendering:
            for anim in prepared:
                anim.begin()
                anim.interpolate(1.0)
                anim.finish()
            duration = max((float(getattr(a, "run_time", 1.0)) for a in prepared), default=0.0)
            self._time += duration
            return self
        for anim in prepared:
            anim.begin()
        duration = max((float(getattr(a, "run_time", 1.0)) for a in prepared), default=0.5)
        fps = max(1, int(getattr(config, "frame_rate", 15) or 15))
        steps = max(2, min(90, int(math.ceil(duration * fps))))
        if not self._frames:
            self._record_frame()
        for i in range(1, steps + 1):
            t = i / steps
            now = t * duration
            for anim in prepared:
                dur = max(float(getattr(anim, "run_time", 1.0)), 1e-9)
                local = min(1.0, now / dur)
                anim.interpolate(local)
            self.update_mobjects(duration / steps)
            self._record_frame()
            self._time += duration / steps
        for anim in prepared:
            anim.finish()
        return self

    # ---- render lifecycle ----

    def render(self, preview=False):
        if not self._constructed:
            self._construct_scene(record=True)
        if self._last_png is None and not self._frames:
            self._record_frame()
        scene_name = getattr(self, "scene_name", None) or self.__class__.__name__
        if scene_name in ("Scene", "ThreeDScene"):
            scene_name = "Scene"
        safe_name = re.sub(r"[^A-Za-z0-9._-]+", "_", str(scene_name)) or "Scene"
        out_dir = os.path.join(str(getattr(config, "video_dir", os.path.join("media", "videos"))), safe_name)
        try:
            os.makedirs(out_dir, exist_ok=True)
        except Exception:
            out_dir = "."
        base = getattr(config, "output_file", None)
        if base:
            base = os.path.splitext(os.path.basename(str(base)))[0] or safe_name
        else:
            base = safe_name
        if self._last_png:
            png_path = os.path.join(out_dir, base + ".png")
            try:
                with open(png_path, "wb") as f:
                    f.write(self._last_png)
                self.last_frame_path = png_path
            except Exception:
                pass
            gif_path = os.path.join(out_dir, base + ".gif")
            if len(self._frames) > 1:
                try:
                    fps = max(1, int(getattr(config, "frame_rate", 15) or 15))
                    self._frames[0].save(
                        gif_path,
                        save_all=True,
                        append_images=self._frames[1:],
                        duration=max(20, int(round(1000.0 / fps))),
                        loop=0,
                        optimize=False,
                    )
                    self.movie_path = gif_path
                except Exception:
                    pass
            self.output_path = self.movie_path or self.last_frame_path or self.last_frame_path
            return self.output_path
        # No image library on this host: still produce a portable SVG frame.
        svg_path = os.path.join(out_dir, base + ".svg")
        try:
            _write_svg(self, svg_path)
            self.last_frame_path = svg_path
            self.output_path = svg_path
        except Exception:
            self.output_path = None
        return self.output_path

    def _construct_scene(self, record=True):
        self._frames = []
        self._last_png = None
        self._constructed = False
        self._rendering = bool(record)
        try:
            self.construct()
        finally:
            self._rendering = False
            self._constructed = True
        if record:
            self._record_frame()

    def construct(self):
        pass

    def _render_png_bytes(self):
        return _render_png_bytes(self)

    def _record_frame(self):
        data = self._render_png_bytes()
        if data:
            self._last_png = data
            try:
                from PIL import Image
                img = Image.open(io.BytesIO(data)).convert("RGB")
                if len(self._frames) < self._max_frames:
                    self._frames.append(img)
            except Exception:
                pass

    def _repr_png_(self):
        try:
            if not self._constructed:
                self._construct_scene(record=True)
            if self._last_png is None:
                self._record_frame()
            return self._last_png
        except Exception:
            return None

    def next_section(self, *args, **kwargs):
        return self

    def add_sound(self, *args, **kwargs):
        return self

    def get_time_progression(self, *args, **kwargs):
        return []

    def set_camera(self, camera):
        self.camera = camera
        return self


class MovingCameraScene(Scene):
    pass


class ZoomedScene(Scene):
    pass


class VectorScene(Scene):
    pass


class ThreeDScene(Scene):
    def set_camera_orientation(self, *args, **kwargs):
        return self

    def move_camera(self, *args, **kwargs):
        return self

    def begin_ambient_camera_rotation(self, *args, **kwargs):
        return self

    def stop_ambient_camera_rotation(self, *args, **kwargs):
        return self

    def add_fixed_in_frame_mobjects(self, *mobjects):
        return self.add(*mobjects)

    def add_fixed_orientation_mobjects(self, *mobjects):
        return self.add(*mobjects)

    def render(self, preview=False):
        return super().render(preview=preview)


class InteractiveScene(Scene):
    pass


# --------------------------------------------------------------------------- convenience


def show_scene(scene):
    """Render [scene] and return the output path (handy in notebook cells)."""
    if not isinstance(scene, Scene):
        raise TypeError("show_scene expects a Scene instance")
    return scene.render()


def play_scene(scene_class, *args, **kwargs):
    scene = scene_class(*args, **kwargs)
    path = scene.render()
    return scene, path


def get_scene(scene_class=Scene, **kwargs):
    return scene_class(**kwargs)
