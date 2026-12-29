"""A lightweight, pure-Python manim_physics-compatible layer.

The upstream ``manim-physics`` package depends on ``pymunk`` and ``shapely``
(and native extensions), none of which have Android/arm64 wheels suitable for
the bundled Chaquopy runtime.  Polars Notes ships this dependency-free layer
for the common notebook workflow::

    from manim import *
    from manim_physics import *

    class Demo(SpaceScene):
        def construct(self):
            p = Pendulum(2)
            self.add(p)
            self.make_rigid_body(*p.bobs)
            p.start_swinging()
            self.wait(4)

It implements the commonly used rigid-mechanics, electromagnetism, optics and
wave classes on top of the bundled ``manim`` compatibility layer.  It is a
compatibility layer, not a port of the full upstream physics engine.
"""

from __future__ import annotations

import math

import manim as _manim
from manim import *  # noqa: F401,F403 - upstream manim_physics re-exports manim
from manim import _as_color, _as_vec, config

try:  # numpy is bundled on-device; keep import optional for tiny host tests
    import numpy as _np
except Exception:  # pragma: no cover - fallback for bare Python test hosts
    _np = None

__version__ = "xnotes-manim-physics-compat-1"


def _vec(value):
    return _as_vec(value)


def _dot(a, b):
    return a.x * b.x + a.y * b.y


def _cross(a, b):
    return a.x * b.y - a.y * b.x


def _unit(value):
    v = _vec(value)
    length = math.hypot(v.x, v.y)
    if length <= 1e-12:
        return Vec(0.0, 0.0)
    return Vec(v.x / length, v.y / length)


def _range_values(rng, default):
    try:
        values = list(rng)
    except Exception:
        values = []
    if len(values) < 2:
        values = list(default)
    if len(values) >= 3:
        lo, hi, step = float(values[0]), float(values[1]), float(values[2])
    else:
        lo, hi = float(values[0]), float(values[1])
        step = 1.0
    if step <= 0 or not math.isfinite(step):
        step = 1.0
    if hi < lo:
        lo, hi = hi, lo
    count = int(math.floor((hi - lo) / step + 1e-9)) + 1
    count = max(1, min(count, 25))
    out = [lo + step * i for i in range(count)]
    if out and out[-1] > hi + 1e-9:
        out = [v for v in out if v <= hi + 1e-9] or [lo]
    return out


def _range_bounds(rng, default):
    values = _range_values(rng, default) if rng is not None else _range_values(default, default)
    if len(values) <= 1:
        return values[0], values[0]
    return values[0], values[-1]


def _style_kwargs(kwargs):
    known = ("color", "stroke_width", "stroke_opacity", "fill_opacity", "z_index")
    return {k: v for k, v in kwargs.items() if k in known}


# --------------------------------------------------------------------------- fields


def _make_arrow_field(field_func, *, x_range=None, y_range=None, color=None,
                      length_func=None, kwargs=None):
    kwargs = dict(kwargs or {})
    x_range = x_range if x_range is not None else kwargs.pop("x_range", [-4, 4, 1])
    y_range = y_range if y_range is not None else kwargs.pop("y_range", [-4, 4, 1])
    if color is None:
        color = kwargs.pop("color", WHITE)
    if length_func is None:
        length_func = kwargs.pop("length_func", None)
    xs = _range_values(x_range, [-4, 4, 1])
    ys = _range_values(y_range, [-4, 4, 1])
    positions = []
    vectors = []
    max_norm = 0.0
    for y in ys:
        for x in xs:
            p = Vec(x, y)
            try:
                v = _vec(field_func(p))
            except Exception:
                v = Vec(0.0, 0.0)
            if not (math.isfinite(v.x) and math.isfinite(v.y)):
                continue
            norm = math.hypot(v.x, v.y)
            if norm <= 1e-12:
                continue
            positions.append(p)
            vectors.append(v)
            max_norm = max(max_norm, norm)
    arrows = []
    if max_norm <= 0:
        return VGroup().set_color(color)
    spacing = 1.0
    if len(xs) > 1:
        spacing = min(spacing, abs(xs[1] - xs[0]))
    if len(ys) > 1:
        spacing = min(spacing, abs(ys[1] - ys[0]))
    max_length = max(0.18, min(0.85, spacing * 0.78))
    for p, v in zip(positions, vectors):
        norm = math.hypot(v.x, v.y)
        unit = Vec(v.x / norm, v.y / norm)
        if length_func is not None:
            try:
                length = float(length_func(norm))
            except Exception:
                length = max_length
        else:
            length = max_length * (0.35 + 0.65 * math.sqrt(norm / max_norm))
        length = max(0.04, min(max_length, length))
        start = p - unit * (length / 2.0)
        end = p + unit * (length / 2.0)
        arrows.append(
            Arrow(
                start,
                end,
                buff=0.0,
                tip_length=max(0.05, min(0.18, length * 0.36)),
                color=color,
                stroke_width=2.0,
            )
        )
    return VGroup(*arrows, color=color)


class Charge(VGroup):
    def __init__(self, magnitude=1, point=ORIGIN, add_glow=True, **kwargs):
        super().__init__(**_style_kwargs(kwargs))
        self.magnitude = magnitude
        self.point = _vec(point)
        self.radius = (abs(magnitude) * 0.4 if abs(magnitude) < 2 else 0.8) * 0.3

        if magnitude > 0:
            color = RED
            layer_colors = [RED_D, RED_A]
            layer_radius = 4.0
            label = VGroup(
                Rectangle(width=0.32 * 1.1, height=0.006 * 1.1),
                Rectangle(width=0.006 * 1.1, height=0.32 * 1.1),
            )
        else:
            color = BLUE
            layer_colors = [ManimColor("#3399FF"), ManimColor("#66B2FF")]
            layer_radius = 2.0
            label = VGroup(Rectangle(width=0.27, height=0.003))

        if add_glow:
            layer_num = 24
            for i in range(layer_num):
                t = (i + 0.5) / layer_num
                try:
                    c = interpolate_color(layer_colors[0], layer_colors[1], t)
                except Exception:
                    c = color
                ring_radius = layer_radius * (t ** 2)
                ring = Arc(
                    radius=ring_radius,
                    angle=TAU,
                    color=c,
                    stroke_width=max(1.0, 10.0 * t / layer_num * layer_radius),
                    stroke_opacity=max(0.02, 0.35 * (1.0 - t)),
                ).shift(self.point)
                self.add(ring)

        dot = Dot(point=self.point, radius=self.radius, color=color)
        label.set_fill(color, 1.0).set_stroke(width=0.0)
        label.scale(self.radius / 0.3).shift(self.point)
        self.add(dot, label)
        for mob in self:
            mob.set_z_index(1)


class ElectricField(VGroup):
    def __init__(self, *charges, **kwargs):
        self.charges = charges
        positions = [charge.get_center() for charge in charges]
        magnitudes = [charge.magnitude for charge in charges]
        group = _make_arrow_field(
            lambda p: self._field_func(p, positions, magnitudes),
            kwargs=kwargs,
        )
        super().__init__(*group.submobjects, **_style_kwargs(kwargs))

    @staticmethod
    def _field_func(p, positions, magnitudes):
        p = _vec(p)
        field = Vec(0.0, 0.0)
        for p0, mag in zip(positions, magnitudes):
            r = p - _vec(p0)
            dist = math.hypot(r.x, r.y)
            if dist < 0.1:
                return Vec(0.0, 0.0)
            field = field + _unit(r) * (float(mag) / (dist * dist))
        return field


class Wire(VMobject):
    def __init__(self, stroke, current=1, samples=16, **kwargs):
        super().__init__(**_style_kwargs(kwargs))
        self.current = float(current)
        self.samples = 16 if samples is None else max(2, int(samples))
        if stroke is not None:
            self._paths = [list(path) for path in getattr(stroke, "_paths", [])]
            for attr in ("_stroke_color", "_stroke_width", "_stroke_opacity",
                         "_fill_color", "_fill_opacity", "_opacity", "_z_index",
                         "_dashed", "_dash_length", "_dash_gap"):
                if hasattr(stroke, attr):
                    setattr(self, attr, getattr(stroke, attr))


class MagneticField(VGroup):
    def __init__(self, *wires, **kwargs):
        self.wires = wires
        segments = []
        currents = []
        for wire in wires:
            samples = max(2, int(getattr(wire, "samples", 16)))
            points = [wire.point_from_proportion(i / samples) for i in range(samples + 1)]
            segments.append(list(zip(points, points[1:])))
            currents.append(float(getattr(wire, "current", 1.0)))
        group = _make_arrow_field(
            lambda p: self._field_func(p, segments, currents),
            kwargs=kwargs,
        )
        super().__init__(*group.submobjects, **_style_kwargs(kwargs))

    @staticmethod
    def _field_func(p, dls, currents):
        p = _vec(p)
        field = Vec(0.0, 0.0)
        for wire_segments, current in zip(dls, currents):
            for a, b in wire_segments:
                a = _vec(a)
                b = _vec(b)
                ab = b - a
                denom = _dot(ab, ab)
                if denom <= 1e-12:
                    continue
                t = max(0.0, min(1.0, _dot(p - a, ab) / denom))
                closest = a + ab * t
                r = p - closest
                dist = math.hypot(r.x, r.y)
                if dist < 0.15:
                    continue
                tangent = Vec(-r.y, r.x)
                seg_len = math.sqrt(denom)
                field = field + tangent * (current * seg_len / (dist * dist * dist + 0.05))
        return field


# --------------------------------------------------------------------------- optics


def _polygon_area(points):
    area = 0.0
    for i in range(len(points)):
        a = points[i]
        b = points[(i + 1) % len(points)]
        area += a.x * b.y - b.x * a.y
    return area / 2.0


def _ensure_ccw(points):
    pts = list(points)
    if len(pts) >= 2 and abs(pts[0] - pts[-1]) < 1e-9:
        pts = pts[:-1]
    if _polygon_area(pts) < 0:
        pts.reverse()
    if pts:
        pts.append(pts[0])
    return pts


def _point_in_polygon(point, path):
    if not path:
        return False
    pts = path[:-1] if len(path) > 1 and abs(path[0] - path[-1]) < 1e-9 else path
    inside = False
    x, y = point.x, point.y
    n = len(pts)
    for i in range(n):
        a = pts[i]
        b = pts[(i + 1) % n]
        if ((a.y > y) != (b.y > y)):
            if b.y != a.y:
                xint = (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x
                if x < xint:
                    inside = not inside
    return inside


def _segment_hit(p, d, a, b):
    """Return (t, normal) for ray p + t*d hitting segment a-b, or None."""
    e = b - a
    denom = _cross(d, e)
    if abs(denom) <= 1e-12:
        return None
    ap = a - p
    t = _cross(ap, e) / denom
    u = _cross(ap, d) / denom
    if t <= 1e-7 or u < -1e-9 or u > 1.0 + 1e-9:
        return None
    # For a CCW polygon, (e.y, -e.x) points outward.
    normal = _unit(Vec(e.y, -e.x))
    return t, normal


def _next_boundary_hit(path, start, direction):
    best = None
    best_t = None
    pts = path[:-1] if len(path) > 1 and abs(path[0] - path[-1]) < 1e-9 else path
    n = len(pts)
    for i in range(n):
        hit = _segment_hit(start, direction, pts[i], pts[(i + 1) % n])
        if hit is None:
            continue
        t, normal = hit
        if best_t is None or t < best_t:
            best_t = t
            best = (t, normal)
    if best is None:
        return None
    t, normal = best
    return start + direction * t, normal


def _refract(direction, normal, eta):
    d = _unit(direction)
    n = _unit(normal)
    # Orient the normal against the incoming direction.
    if _dot(d, n) > 0:
        n = -n
    cosi = max(-1.0, min(1.0, -_dot(d, n)))
    k = 1.0 - eta * eta * (1.0 - cosi * cosi)
    if k < 0:
        reflected = d + n * (2.0 * cosi)
        return _unit(reflected), True
    transmitted = d * eta + n * (eta * cosi - math.sqrt(k))
    return _unit(transmitted), False


class Lens(VMobject):
    def __init__(self, f, d, n=1.52, **kwargs):
        super().__init__(**_style_kwargs(kwargs))
        self.f = float(f)
        self.d = max(0.05, float(d))
        self.n = max(1.01, float(n))
        radius = max(abs(self.f) * 0.8, self.d * 1.5, 0.2)
        self.r = radius
        if self.f > 0:
            a = max(0.02, radius - self.d / 2.0)
            if a >= radius:
                a = radius * 0.9
            h = math.sqrt(max(1e-6, radius * radius - a * a))
            left = []
            right = []
            steps = 28
            for i in range(steps + 1):
                y = -h + (2.0 * h) * i / steps
                dx = math.sqrt(max(0.0, radius * radius - y * y))
                left.append(Vec(a - dx, y))
                right.append(Vec(-a + dx, y))
            path = left + list(reversed(right))
            self._centers = (Vec(a, 0.0), Vec(-a, 0.0))
        else:
            h = max(1.0, min(4.5, abs(self.f) * 0.45 + self.d * 0.8))
            left = []
            right = []
            steps = 28
            for i in range(steps + 1):
                y = -h + (2.0 * h) * i / steps
                frac = abs(y) / h
                half_w = self.d * (0.22 + 0.72 * frac * frac)
                left.append(Vec(-half_w, y))
                right.append(Vec(half_w, y))
            path = left + list(reversed(right))
            half_offset = radius + self.d / 2.0
            self._centers = (Vec(-half_offset, 0.0), Vec(half_offset, 0.0))
        self._paths = [_ensure_ccw(path)]
        self._fill_color = self._stroke_color
        self._fill_opacity = max(self._fill_opacity, 0.15)

    @property
    def C(self):
        return self._centers

    def shift(self, *vectors):
        before = self.get_center()
        super().shift(*vectors)
        after = self.get_center()
        delta = after - before
        if abs(delta) > 1e-12:
            self._centers = (self._centers[0] + delta, self._centers[1] + delta)
        return self


def snell(i_ang, n):
    return math.asin(max(-1.0, min(1.0, math.sin(float(i_ang)) / float(n))))


def antisnell(r_ang, n):
    return math.asin(max(-1.0, min(1.0, math.sin(float(r_ang)) * float(n))))


def intersection(vmob1, vmob2):
    pts = []
    p1 = vmob1._paths[0] if getattr(vmob1, "_paths", None) else []
    p2 = vmob2._paths[0] if getattr(vmob2, "_paths", None) else []
    if len(p1) < 2 or len(p2) < 2:
        if _np is not None:
            return _np.zeros((0, 3))
        return pts
    for i in range(len(p1) - 1):
        a, b = p1[i], p1[i + 1]
        e = b - a
        for j in range(len(p2) - 1):
            c, d = p2[j], p2[j + 1]
            f = d - c
            denom = _cross(e, f)
            if abs(denom) <= 1e-12:
                continue
            ac = c - a
            t = _cross(ac, f) / denom
            u = _cross(ac, e) / denom
            if -1e-9 <= t <= 1.0 + 1e-9 and -1e-9 <= u <= 1.0 + 1e-9:
                hit = a + e * t
                pts.append(hit)
    if _np is not None:
        return _np.array([[p.x, p.y, 0.0] for p in pts]) if pts else _np.zeros((0, 3))
    return pts


class Ray(Line):
    def __init__(self, start, direction, init_length=5, propagate=None, **kwargs):
        start_v = _vec(start)
        dir_v = _unit(direction)
        self.init_length = float(init_length)
        self.propagated = False
        super().__init__(start_v, start_v + dir_v * self.init_length, buff=0.0, **kwargs)
        if propagate:
            self.propagate(*propagate)

    def propagate(self, *lenses):
        pos = _vec(self._start_point)
        direction = _unit(self._end_point - self._start_point)
        if abs(direction) <= 1e-12:
            return
        points = [pos]
        remaining = list(lenses)
        for _ in range(len(remaining) + 2):
            if not remaining:
                break
            best = None
            best_hit = None
            best_t = None
            best_lens = None
            for lens in remaining:
                path = lens._paths[0] if getattr(lens, "_paths", None) else []
                if len(path) < 3:
                    continue
                hit = _next_boundary_hit(path, pos, direction)
                if hit is None:
                    continue
                hit_point, normal = hit
                t = abs(hit_point - pos)
                if best_t is None or t < best_t:
                    best_t = t
                    best = (hit_point, normal)
                    best_lens = lens
            if best is None or best_lens is None:
                break
            remaining.remove(best_lens)
            path = best_lens._paths[0]
            inside = _point_in_polygon(pos, path)
            for _bounce in range(10):
                hit = _next_boundary_hit(path, pos, direction)
                if hit is None:
                    break
                hit_point, normal = hit
                eta = (1.0 / best_lens.n) if inside else best_lens.n
                new_dir, reflected = _refract(direction, normal, eta)
                points.append(hit_point)
                if reflected:
                    direction = new_dir
                    pos = hit_point + direction * 1e-4
                    continue
                direction = new_dir
                pos = hit_point + direction * 1e-4
                inside = not inside
                if not inside:
                    break
        points.append(pos + direction * max(self.init_length, 1.0))
        self._start_point = points[0]
        self._end_point = points[-1]
        self._paths = [points]
        self.propagated = True


# --------------------------------------------------------------------------- rigid mechanics


class _Body:
    def __init__(self, mob, position, dynamic=True, elasticity=0.8, friction=0.8):
        self.mob = mob
        self.pos = _vec(position)
        self.vel = Vec(0.0, 0.0)
        self.angle = float(getattr(mob, "_rotation", 0.0))
        self.ang_vel = 0.0
        self.dynamic = bool(dynamic)
        self.sleeping = False
        self.elasticity = float(elasticity)
        self.friction = float(friction)
        self.kind = "circle"
        self.radius = max(0.05, max(mob.get_width(), mob.get_height()) * 0.5)

    @property
    def position(self):
        return (self.pos.x, self.pos.y)

    @position.setter
    def position(self, value):
        self.pos = _vec(value)

    @property
    def is_sleeping(self):
        return bool(self.sleeping)

    def activate(self):
        self.sleeping = False
        self.dynamic = True

    def sleep(self):
        self.sleeping = True


class _StaticBody:
    def __init__(self, position=ORIGIN):
        self.position = (position.x, position.y)
        self.is_sleeping = True


class _Joint:
    def __init__(self, a, b, length):
        self.a = a
        self.b = b
        self.length = float(length)


class Space(Mobject):
    def __init__(self, gravity=(0, -9.81), **kwargs):
        super().__init__(**_style_kwargs(kwargs))
        self.gravity = (float(gravity[0]), float(gravity[1]))
        self.space = self


def get_angle(mob):
    return float(getattr(mob, "_rotation", 0.0))


def get_shape(mob):
    if isinstance(mob, Circle) or isinstance(mob, Dot):
        shape = ("circle", max(0.03, float(getattr(mob, "radius", mob.get_width() * 0.5))))
    elif isinstance(mob, Rectangle):
        shape = ("box", max(0.02, float(mob.get_width())), max(0.02, float(mob.get_height())))
    elif isinstance(mob, Line):
        shape = ("line", mob.get_start(), mob.get_end())
    elif isinstance(mob, Polygon) or getattr(mob, "_paths", None):
        shape = ("poly", max(0.02, float(mob.get_width())), max(0.02, float(mob.get_height())))
    else:
        shape = ("box", max(0.02, float(mob.get_width())), max(0.02, float(mob.get_height())))
    try:
        mob.shape = shape
    except Exception:
        pass
    return shape


def _simulate(mob, dt=0.0):
    body = getattr(mob, "body", None)
    if body is None or not isinstance(body, _Body):
        return
    center = mob.get_center()
    delta = body.pos - center
    if abs(delta) > 1e-12:
        mob.shift(delta)
    old_angle = float(getattr(mob, "angle", body.angle))
    diff = body.angle - old_angle
    if abs(diff) > 1e-12:
        mob.rotate(diff, about_point=body.pos)
    mob.angle = body.angle


def _step(space, dt):
    scene = getattr(space, "_scene", None)
    if scene is not None:
        scene._step_physics(dt)


def _closest_on_segment(p, a, b):
    ab = b - a
    denom = _dot(ab, ab)
    if denom <= 1e-12:
        return a
    t = max(0.0, min(1.0, _dot(p - a, ab) / denom))
    return a + ab * t


class SpaceScene(Scene):
    GRAVITY = (0.0, -9.81)

    def __init__(self, renderer=None, **kwargs):
        self.space = Space(gravity=self.GRAVITY)
        self.space._scene = self
        self._bodies = []
        self._joints = []
        self._static_segments = []
        self._static_circles = []
        super().__init__(**kwargs)

    def setup(self):
        return None

    def add(self, *mobjects):
        for mob in mobjects:
            if mob is None:
                continue
            try:
                subtree = [mob] + list(mob._subtree_all())
            except Exception:
                subtree = [mob]
            for obj in subtree:
                try:
                    setattr(obj, "_spacescene", self)
                except Exception:
                    pass
        return super().add(*mobjects)

    def _flatten(self, mobs):
        out = []
        for mob in mobs:
            if mob is None:
                continue
            if isinstance(mob, Group) and getattr(mob, "body", None) is None and not isinstance(mob, Pendulum):
                if mob.submobjects:
                    out.extend(self._flatten(mob.submobjects))
                    continue
            out.append(mob)
        return out

    def _in_scene(self, target):
        for root in self.mobjects:
            try:
                if any(obj is target for obj in root._subtree_all()):
                    return True
            except Exception:
                if root is target:
                    return True
        return False

    def _body_for(self, mob):
        return getattr(mob, "body", None)

    def add_body(self, body):
        mob = getattr(body, "mob", None)
        if mob is not None and body not in self._bodies:
            self._bodies.append(body)

    def make_rigid_body(self, *mobs, elasticity=0.8, density=1, friction=0.8):
        for mob in self._flatten(mobs):
            existing = getattr(mob, "body", None)
            if isinstance(existing, _Body):
                if existing not in self._bodies:
                    self._bodies.append(existing)
                existing.activate()
                existing.elasticity = float(elasticity)
                existing.friction = float(friction)
                mob.spacescene = self
                continue
            if not self._in_scene(mob):
                self.add(mob)
            body = _Body(mob, mob.get_center(), dynamic=True,
                         elasticity=elasticity, friction=friction)
            shape = get_shape(mob)
            if shape[0] == "circle":
                body.kind = "circle"
                body.radius = shape[1]
            else:
                body.kind = "box"
                body.radius = max(0.05, max(mob.get_width(), mob.get_height()) * 0.5)
            mob.body = body
            mob.angle = body.angle
            mob.spacescene = self
            self._bodies.append(body)
            updater = (lambda m, dt=0.0: _simulate(m, dt))
            mob._physics_updater = updater
            mob.add_updater(updater)
        return self

    def _static_shapes(self, mob):
        shape = get_shape(mob)
        if isinstance(mob, Line):
            a, b = mob.get_start(), mob.get_end()
            self._static_segments.append((a, b))
            return
        if isinstance(mob, Circle) or isinstance(mob, Dot):
            self._static_circles.append((mob.get_center(), max(0.03, float(getattr(mob, "radius", mob.get_width() * 0.5)))))
            return
        paths = getattr(mob, "_paths", None)
        if paths:
            for path in paths:
                if len(path) < 2:
                    continue
                closed = len(path) >= 3 and abs(path[0] - path[-1]) < 1e-9
                count = len(path) if closed else len(path) - 1
                for i in range(max(0, count)):
                    a = path[i]
                    b = path[(i + 1) % len(path)]
                    if abs(b - a) > 1e-9:
                        self._static_segments.append((a, b))
            return
        l, r, b, t = mob._bbox()
        corners = [Vec(l, b), Vec(r, b), Vec(r, t), Vec(l, t)]
        for i in range(4):
            self._static_segments.append((corners[i], corners[(i + 1) % 4]))

    def make_static_body(self, *mobs, elasticity=1.0, friction=0.8):
        for mob in self._flatten(mobs):
            if isinstance(getattr(mob, "body", None), _StaticBody):
                continue
            mob.body = _StaticBody(mob.get_center())
            mob.spacescene = self
            try:
                mob._static_elasticity = float(elasticity)
                mob._static_friction = float(friction)
            except Exception:
                pass
            self._static_shapes(mob)
        return self

    def stop_rigidity(self, *mobs):
        for mob in self._flatten(mobs):
            body = getattr(mob, "body", None)
            if isinstance(body, _Body):
                body.sleep()
                if body in self._bodies:
                    self._bodies.remove(body)

    def _solve_joint(self, joint):
        a, b = joint.a, joint.b
        pa = a.pos if isinstance(a, _Body) else _vec(a)
        pb = b.pos if isinstance(b, _Body) else _vec(b)
        delta = pb - pa
        dist = math.hypot(delta.x, delta.y)
        if dist <= 1e-9 or joint.length <= 1e-9:
            return
        normal = Vec(delta.x / dist, delta.y / dist)
        error = dist - joint.length
        a_dynamic = isinstance(a, _Body) and a.dynamic
        b_dynamic = isinstance(b, _Body) and b.dynamic
        if a_dynamic and b_dynamic:
            a.pos = a.pos + normal * (error * 0.5)
            b.pos = b.pos - normal * (error * 0.5)
            rel = b.vel - a.vel
            vn = _dot(rel, normal)
            b.vel = b.vel - normal * (vn * 0.5)
            a.vel = a.vel + normal * (vn * 0.5)
        elif b_dynamic:
            b.pos = b.pos - normal * error
            vn = _dot(b.vel, normal)
            b.vel = b.vel - normal * vn
        elif a_dynamic:
            a.pos = a.pos + normal * error
            vn = _dot(a.vel, normal)
            a.vel = a.vel - normal * vn

    def _resolve_static(self, body):
        r = body.radius
        for a, b in self._static_segments:
            q = _closest_on_segment(body.pos, a, b)
            rv = body.pos - q
            dist = math.hypot(rv.x, rv.y)
            if dist >= r:
                continue
            seg = b - a
            if dist <= 1e-9:
                normal = _unit(Vec(-seg.y, seg.x))
            else:
                normal = Vec(rv.x / dist, rv.y / dist)
            body.pos = body.pos + normal * (r - dist)
            vn = _dot(body.vel, normal)
            if vn < 0:
                body.vel = body.vel - normal * ((1.0 + body.elasticity) * vn)
                tangent = Vec(-normal.y, normal.x)
                tv = _dot(body.vel, tangent)
                body.vel = body.vel - tangent * (tv * min(0.25, body.friction * 0.15))
        for center, cr in self._static_circles:
            rv = body.pos - center
            dist = math.hypot(rv.x, rv.y)
            min_dist = r + cr
            if dist >= min_dist:
                continue
            normal = _unit(rv) if dist > 1e-9 else Vec(0.0, 1.0)
            body.pos = body.pos + normal * (min_dist - dist)
            vn = _dot(body.vel, normal)
            if vn < 0:
                body.vel = body.vel - normal * ((1.0 + body.elasticity) * vn)

    def _resolve_pair(self, a, b):
        delta = b.pos - a.pos
        dist = math.hypot(delta.x, delta.y)
        min_dist = a.radius + b.radius
        if dist >= min_dist or dist <= 1e-9:
            return
        normal = Vec(delta.x / dist, delta.y / dist)
        overlap = min_dist - dist
        a.pos = a.pos - normal * (overlap * 0.5)
        b.pos = b.pos + normal * (overlap * 0.5)
        rel = b.vel - a.vel
        vn = _dot(rel, normal)
        if vn < 0:
            e = max(a.elasticity, b.elasticity)
            impulse = -(1.0 + e) * vn * 0.5
            a.vel = a.vel - normal * impulse
            b.vel = b.vel + normal * impulse

    def _step_physics(self, dt):
        if dt <= 0:
            return
        gx, gy = self.space.gravity
        active = [b for b in self._bodies if b.dynamic and not b.sleeping]
        for body in active:
            body.vel = body.vel + Vec(gx * dt, gy * dt)
            body.pos = body.pos + body.vel * dt
            body.angle += body.ang_vel * dt
        for _ in range(6):
            for joint in list(self._joints):
                self._solve_joint(joint)
        for body in active:
            self._resolve_static(body)
        for i in range(len(active)):
            for j in range(i + 1, len(active)):
                self._resolve_pair(active[i], active[j])

    def wait(self, duration=1.0, stop_condition=None, **kwargs):
        duration = float(duration or 0.0)
        if not getattr(self, "_rendering", False) or duration <= 0:
            return super().wait(duration, stop_condition, **kwargs)
        fps = max(1, int(getattr(config, "frame_rate", 15) or 15))
        steps = max(1, min(90, int(math.ceil(duration * fps))))
        dt = duration / steps
        if not getattr(self, "_frames", None):
            self._record_frame()
        for _ in range(steps):
            self.update_mobjects(dt)
            self._record_frame()
            self._time += dt
        return self

    def update_mobjects(self, dt=0.0):
        if dt and dt > 0:
            steps = max(1, min(90, int(math.ceil(float(dt) / (1.0 / 120.0)))))
            sub = float(dt) / steps
            for _ in range(steps):
                self._step_physics(sub)
        return super().update_mobjects(dt)


class MultiPendulum(VGroup):
    def __init__(self, *bobs, pivot_point=UP * 2, rod_style=None, bob_style=None, **kwargs):
        rod_style = dict(rod_style or {})
        bob_style = dict(bob_style if bob_style is not None else {"radius": 0.1, "color": ORANGE, "fill_opacity": 1})
        self.pivot_point = _vec(pivot_point)
        positions = [_vec(i) for i in bobs]
        self._bob_positions = positions
        self.bobs = VGroup(*[Circle(**bob_style).move_to(pos) for pos in positions])
        self.pins = [self.pivot_point] + positions
        self.rods = VGroup()
        if positions:
            self.rods.add(Line(self.pivot_point, positions[0], **rod_style))
            for i in range(len(positions) - 1):
                self.rods.add(Line(positions[i], positions[i + 1], **rod_style))
        self._joint_objs = []
        self._rod_updaters = []
        self._swinging = False
        super().__init__(**_style_kwargs(kwargs))
        self.add(self.rods, self.bobs)

    def _scene_ref(self):
        if len(self.bobs):
            bob = self.bobs[0]
            for attr in ("spacescene", "_spacescene"):
                scene = getattr(bob, attr, None)
                if scene is not None and not callable(scene):
                    return scene
        for attr in ("spacescene", "_spacescene"):
            scene = getattr(self, attr, None)
            if scene is not None and not callable(scene):
                return scene
        return None

    def _redraw_rod(self, rod, pins, i):
        a = pins[i]
        b = pins[i + 1]
        pa = a.pos if isinstance(a, _Body) else _vec(a)
        pb = b.pos if isinstance(b, _Body) else _vec(b)
        rod._start_point = pa
        rod._end_point = pb
        rod._paths = [[pa, pb]]

    def start_swinging(self):
        scene = self._scene_ref()
        if scene is None:
            raise RuntimeError("Add the pendulum to a SpaceScene before calling start_swinging()")
        if not isinstance(scene, SpaceScene):
            raise RuntimeError("start_swinging() requires a SpaceScene")
        if self._swinging:
            return
        for bob in self.bobs:
            # Also handles restarting after end_swinging(): the existing body is
            # reactivated and re-added to the scene's body list.
            scene.make_rigid_body(bob)
            bob.spacescene = scene
        pins = [self.pivot_point]
        bodies = [bob.body for bob in self.bobs]
        pin_objects = [self.pivot_point] + bodies
        for i in range(len(pin_objects) - 1):
            a = pin_objects[i]
            b = pin_objects[i + 1]
            pa = a.pos if isinstance(a, _Body) else _vec(a)
            pb = b.pos if isinstance(b, _Body) else _vec(b)
            length = math.hypot((pb - pa).x, (pb - pa).y)
            joint = _Joint(a, b, length)
            self._joint_objs.append(joint)
            scene._joints.append(joint)
        for i in range(len(self.rods.submobjects)):
            rod = self.rods.submobjects[i]
            updater = (lambda m, dt=0.0, idx=i: self._redraw_rod(m, [self.pivot_point] + [b.body for b in self.bobs], idx))
            self._rod_updaters.append((rod, updater))
            rod.add_updater(updater)
        self._swinging = True

    def end_swinging(self):
        scene = self._scene_ref()
        if scene is not None and isinstance(scene, SpaceScene):
            ids = {id(j) for j in self._joint_objs}
            scene._joints = [j for j in scene._joints if id(j) not in ids]
            scene.stop_rigidity(*self.bobs)
        for rod, updater in self._rod_updaters:
            rod.remove_updater(updater)
        self._rod_updaters = []
        self._joint_objs = []
        self._swinging = False


class Pendulum(MultiPendulum):
    def __init__(self, length=3.5, initial_theta=0.3, pivot_point=UP * 2,
                 rod_style=None, bob_style=None, **kwargs):
        self.length = float(length)
        self.pivot_point = _vec(pivot_point)
        point = self.pivot_point + (
            RIGHT * (math.sin(float(initial_theta)) * self.length)
            + DOWN * (math.cos(float(initial_theta)) * self.length)
        )
        if bob_style is None:
            bob_style = {"radius": 0.25, "color": ORANGE, "fill_opacity": 1}
        super().__init__(
            point,
            pivot_point=self.pivot_point,
            rod_style=rod_style,
            bob_style=bob_style,
            **kwargs,
        )


# --------------------------------------------------------------------------- waves


class RadialWave(VMobject):
    def __init__(self, *sources, wavelength=1, period=1, amplitude=0.1,
                 x_range=[-5, 5], y_range=[-5, 5], **kwargs):
        style = _style_kwargs(kwargs)
        # Surface-style callers often pass stroke_width=0 with checkerboard_colors;
        # keep the 2D mesh visible in that case.
        if float(style.get("stroke_width", 1.0) or 0.0) <= 0.0:
            style["stroke_width"] = 0.6
        if "color" not in style:
            checker = kwargs.get("checkerboard_colors")
            if isinstance(checker, (list, tuple)) and checker:
                style["color"] = checker[0]
        super().__init__(**style)
        self.wavelength = max(1e-6, float(wavelength))
        self.period = max(1e-6, float(period))
        self.amplitude = float(amplitude)
        self.time = 0.0
        self.sources = [_vec(s) for s in sources]
        self.x_range = x_range
        self.y_range = y_range
        self._x_lo, self._x_hi = _range_bounds(x_range, [-5, 5])
        self._y_lo, self._y_hi = _range_bounds(y_range, [-5, 5])
        self._wave_updater = None
        self._refresh_paths()

    def _wave_z(self, u, v):
        z = 0.0
        k = TAU / self.wavelength
        phase = TAU * self.time / self.period
        for source in self.sources:
            r = math.hypot(u - source.x, v - source.y)
            z += self.amplitude * math.sin(k * r - phase)
        return z

    def _refresh_paths(self):
        paths = []
        y_count = 9
        x_samples = 56
        for row in range(y_count):
            v = self._y_lo + (self._y_hi - self._y_lo) * row / max(1, y_count - 1)
            path = []
            for i in range(x_samples + 1):
                u = self._x_lo + (self._x_hi - self._x_lo) * i / x_samples
                path.append(Vec(u, v + self._wave_z(u, v)))
            paths.append(path)
        self._paths = paths

    def _update_wave(self, mob, dt):
        self.time += float(dt)
        self._refresh_paths()

    def set(self, **kwargs):
        if "time" in kwargs:
            self.time = float(kwargs.pop("time"))
            self._refresh_paths()
        return super().set(**kwargs)

    def start_wave(self):
        if self._wave_updater is None:
            self._wave_updater = (lambda m, dt=0.0: self._update_wave(m, dt))
            self.add_updater(self._wave_updater)
        return self

    def stop_wave(self):
        if self._wave_updater is not None:
            self.remove_updater(self._wave_updater)
            self._wave_updater = None
        return self


class LinearWave(RadialWave):
    def __init__(self, wavelength=1, period=1, amplitude=0.1,
                 x_range=[-5, 5], y_range=[-5, 5], **kwargs):
        super().__init__(
            ORIGIN,
            wavelength=wavelength,
            period=period,
            amplitude=amplitude,
            x_range=x_range,
            y_range=y_range,
            **kwargs,
        )

    def _wave_z(self, u, v):
        return self.amplitude * math.sin(TAU * u / self.wavelength - TAU * self.time / self.period)


class StandingWave(ParametricFunction):
    def __init__(self, n=2, length=4, period=1, amplitude=1, **kwargs):
        self.n = int(n)
        self.length = float(length)
        self.period = max(1e-6, float(period))
        self.amplitude = float(amplitude)
        self.time = 0.0
        self.kwargs = dict(kwargs)
        super().__init__(
            lambda t: Vec(t, self.amplitude * math.sin(self.n * PI * t / self.length)),
            t_range=[0, self.length],
            **_style_kwargs(kwargs),
        )
        self.shift(Vec(-self.length / 2.0, 0.0))
        self._wave_updater = None

    def _sample_path(self):
        center = getattr(self, "wave_center", self.get_center())
        pts = []
        samples = 96
        for i in range(samples + 1):
            t = self.length * i / samples
            y = self.amplitude * math.sin(self.n * PI * t / self.length) * math.cos(TAU * self.time / self.period)
            pts.append(Vec(center.x + t - self.length / 2.0, center.y + y))
        return pts

    def _update_wave(self, mob, dt):
        self.time += float(dt)
        self._paths = [self._sample_path()]

    def set(self, **kwargs):
        if "time" in kwargs:
            self.time = float(kwargs.pop("time"))
            self._paths = [self._sample_path()]
        return super().set(**kwargs)

    def start_wave(self):
        self.wave_center = self.get_center()
        if self._wave_updater is None:
            self._wave_updater = (lambda m, dt=0.0: self._update_wave(m, dt))
            self.add_updater(self._wave_updater)
        return self

    def stop_wave(self):
        if self._wave_updater is not None:
            self.remove_updater(self._wave_updater)
            self._wave_updater = None
        return self


# --------------------------------------------------------------------------- exports

_MANIM_EXPORTS = {name for name in dir(_manim) if not name.startswith("_")}
_PHYSICS_EXPORTS = {
    "Charge", "ElectricField", "Wire", "MagneticField",
    "Lens", "Ray", "snell", "antisnell", "intersection",
    "Space", "SpaceScene", "Pendulum", "MultiPendulum",
    "get_shape", "get_angle", "LinearWave", "RadialWave", "StandingWave",
}
__all__ = sorted(_MANIM_EXPORTS | _PHYSICS_EXPORTS)


def _register_submodules():
    """Expose upstream module paths (e.g. manim_physics.optics.lenses)."""
    import sys as _sys
    import types as _types

    package = _sys.modules[__name__]

    def make_module(name, extras, parent=None, attr=None):
        module = _types.ModuleType(name)
        module.__package__ = name.rsplit(".", 1)[0] if "." in name else name
        module.__path__ = []
        for key in _MANIM_EXPORTS:
            if key not in globals():
                continue
            if key in _PHYSICS_EXPORTS and key not in extras:
                continue
            try:
                setattr(module, key, globals()[key])
            except Exception:
                pass
        for key in extras:
            if key in globals():
                setattr(module, key, globals()[key])
        module.__all__ = sorted((_MANIM_EXPORTS - _PHYSICS_EXPORTS) | set(extras))
        _sys.modules[name] = module
        if parent is not None and attr:
            try:
                setattr(parent, attr, module)
            except Exception:
                pass
        return module

    optics = make_module(__name__ + ".optics", {"Lens", "Ray", "snell", "antisnell", "intersection"}, package, "optics")
    make_module(__name__ + ".optics.lenses", {"Lens", "snell", "antisnell", "intersection"}, optics, "lenses")
    make_module(__name__ + ".optics.rays", {"Ray"}, optics, "rays")

    em = make_module(__name__ + ".electromagnetism", {"Charge", "ElectricField", "Wire", "MagneticField"}, package, "electromagnetism")
    make_module(__name__ + ".electromagnetism.electrostatics", {"Charge", "ElectricField"}, em, "electrostatics")
    make_module(__name__ + ".electromagnetism.magnetostatics", {"Wire", "MagneticField"}, em, "magnetostatics")

    mechanics = make_module(
        __name__ + ".rigid_mechanics",
        {"Space", "SpaceScene", "Pendulum", "MultiPendulum", "get_shape", "get_angle"},
        package, "rigid_mechanics",
    )
    make_module(__name__ + ".rigid_mechanics.pendulum", {"Pendulum", "MultiPendulum", "SpaceScene"}, mechanics, "pendulum")
    make_module(
        __name__ + ".rigid_mechanics.rigid_mechanics",
        {"Space", "SpaceScene", "get_shape", "get_angle"},
        mechanics, "rigid_mechanics",
    )

    make_module(__name__ + ".wave", {"LinearWave", "RadialWave", "StandingWave"}, package, "wave")


_register_submodules()
