"""In-process scientific Python kernel used by Polars Notes.

There is one Chaquopy Python VM per app process.  Every note gets an isolated logical
session (namespace, execution counter, working directory and path sandbox) in
``_SESSIONS``.  The Java side serialises access through a single scheduler, so Python
code is only ever executing for one note at a time, but namespaces and variables never
leak between notes.

The module deliberately has no hard dependency on NumPy/SciPy/SymPy/Matplotlib or
Pillow at import time.  They are imported lazily by user cells; if a package is present
the rich-output renderer recognises its objects.
"""

from __future__ import annotations

import ast
import base64
import builtins
import contextlib
import gc
import io
import ipaddress
import json
import os
import socket
import ssl
import stat
import subprocess
import sys
import threading
import time
import traceback
import types
import warnings

_SESSIONS = {}
_INTERNAL_DIRS = {"config": "", "cache": ""}
_PACKAGES_DIR = ""
_ACTIVE_OUTPUTS = None
_MAX_TEXT = 60000
_MAX_TABLE_ROWS = 50
_MAX_OUTPUTS = 16
_MAX_VARIABLES = 80
_MAX_TABLE_COLS = 32
_MEMORY_SOFT_KB = 0
_MEMORY_HARD_KB = 0
_MEMORY_MONITOR_STARTED = False

# Keep the real functions before installing the sandbox wrappers.
_real_builtins_open = builtins.open
_real_os_exit = os._exit
_real_io_open = io.open
_real_os_open = os.open
_real_listdir = os.listdir
_real_scandir = os.scandir
_real_chdir = os.chdir
_real_getcwd = os.getcwd
_real_mkdir = os.mkdir
_real_makedirs = os.makedirs
_real_remove = os.remove
_real_unlink = os.unlink
_real_rename = os.rename
_real_replace = os.replace
_real_rmdir = os.rmdir
_real_stat = os.stat
_real_lstat = os.lstat
_real_access = os.access
_real_symlink = os.symlink
_real_link = os.link
_real_abspath = os.path.abspath
_real_realpath = os.path.realpath
_real_normpath = os.path.normpath
_real_join = os.path.join
_real_commonpath = os.path.commonpath
_real_import = builtins.__import__
_real_thread_start = threading.Thread.start
_real_start_new_thread = getattr(__import__("_thread"), "start_new_thread", None)
_real_ctypes_cdll = None
_real_ctypes_pydll = None
_real_fileio = io.FileIO
_real_ssl_wrap_socket = ssl.SSLContext.wrap_socket
_real_ssl_wrap_bio = ssl.SSLContext.wrap_bio

_guard = threading.local()
_PATCHED = False
_PROCESS_PATCHED = False
_REAL_THREAD_WRAPPED = False
_BLOCKED_MODULES = frozenset({
    # ``subprocess`` itself may be imported so libraries/tests can inspect it, but every
    # process-starting entry point (subprocess.Popen/run/call/check_*, os/posix fork/exec/
    # spawn/system/popen, _posixsubprocess.fork_exec, multiprocessing, pty) stays denied.
    "_posixsubprocess", "posix", "ctypes", "_ctypes", "cffi", "_cffi_backend",
    "java", "java.android", "java.chaquopy", "chaquopy", "xnotes_kernel",
    "multiprocessing", "pty",
})
_ALLOWED_READ_PREFIXES = []
_TRUSTED_WRITE_PREFIXES = []
# Read-only system paths scientific libraries may inspect (fonts, CPU info, timezone data).
# Only accepted for library frames, never for user cells; app/private data stays blocked.
_SYSTEM_READ_PREFIXES = ("/system", "/vendor", "/product", "/odm", "/apex", "/proc", "/sys", "/etc")
_NETWORK_ALLOWED_PORT = 443
_NETWORK_PATCHED = False
_NETWORK_NAT64 = (
    ipaddress.ip_network("64:ff9b::/96"),
    ipaddress.ip_network("64:ff9b:1::/48"),
)


def _sync_packages_dir(packages_dir: str) -> None:
    """Point sys.path at the app-private pure-Python package directory."""
    global _PACKAGES_DIR
    old = _PACKAGES_DIR
    if packages_dir:
        try:
            _real_makedirs(packages_dir, exist_ok=True)
        except OSError:
            pass
        _PACKAGES_DIR = _real_realpath(packages_dir)
    if old:
        while old in sys.path:
            sys.path.remove(old)
    if _PACKAGES_DIR and _PACKAGES_DIR not in sys.path:
        sys.path.append(_PACKAGES_DIR)


def _configure_network_defaults() -> None:
    """Point Python HTTPS verification at Chaquopy's bundled CA store when available."""
    try:
        existing = os.environ.get("SSL_CERT_FILE", "")
        if existing:
            try:
                if stat.S_ISREG(_real_stat(existing).st_mode):
                    return
            except OSError:
                pass
        kernel_file = _real_realpath(__file__ or "")
        if not kernel_file:
            return
        chaquopy_root = os.path.dirname(os.path.dirname(os.path.dirname(kernel_file)))
        cacert = _real_join(chaquopy_root, "cacert.pem")
        try:
            if not stat.S_ISREG(_real_stat(cacert).st_mode):
                return
        except OSError:
            return
        os.environ["SSL_CERT_FILE"] = cacert
        os.environ.setdefault("REQUESTS_CA_BUNDLE", cacert)
        os.environ.setdefault("CURL_CA_BUNDLE", cacert)
    except Exception:
        pass


def configure(config_dir: str = "", cache_dir: str = "", packages_dir: str = "") -> None:
    """Called by the Android host once when the engine boots."""
    _configure_network_defaults()
    # Older scientific packages (e.g. Matplotlib 3.6 with pyparsing 3.x) emit
    # DeprecationWarnings that would otherwise flood the notebook's stderr block.
    warnings.filterwarnings(
        "ignore",
        category=DeprecationWarning,
        module=r"(matplotlib|mpl_toolkits|PIL|numpy|scipy|sympy|pyparsing|fontTools|dateutil|pkg_resources)(\..*)?",
    )
    _sync_packages_dir(packages_dir)
    if config_dir:
        _INTERNAL_DIRS["config"] = _real_realpath(config_dir)
        try:
            _real_makedirs(config_dir, exist_ok=True)
        except OSError:
            pass
        os.environ["MPLCONFIGDIR"] = config_dir
        os.environ["XDG_CACHE_HOME"] = config_dir
        os.environ["XDG_CONFIG_HOME"] = config_dir
    # Headless Agg backend for every notebook session.
    os.environ["MPLBACKEND"] = "Agg"
    if cache_dir:
        _INTERNAL_DIRS["cache"] = _real_realpath(cache_dir)
        try:
            _real_makedirs(cache_dir, exist_ok=True)
        except OSError:
            pass
    _collect_allowed_read_prefixes()


def _is_session_or_note_data(real: str) -> bool:
    """True for user notebook sandbox roots or private note data, never bundled Python code."""
    try:
        for session in list(_SESSIONS.values()):
            root = session.get("root")
            if root:
                rr = _real_realpath(root)
                if real == rr or real.startswith(rr + os.sep):
                    return True
    except Exception:
        pass
    # Notebook sandboxes live under .../python_notes/<hash>/sandbox; the managed package
    # directory and engine config/cache are explicitly whitelisted below.
    if "/python_notes/" in real and (real.endswith("/sandbox") or "/sandbox/" in real):
        return True
    return False


def _collect_allowed_read_prefixes() -> None:
    global _ALLOWED_READ_PREFIXES, _TRUSTED_WRITE_PREFIXES
    roots = set()
    candidates = [sys.prefix, os.path.dirname(__file__ or "")]
    try:
        import site

        if site.getsitepackages:
            candidates.extend(site.getsitepackages())
    except Exception:
        pass
    for entry in list(sys.path):
        if entry:
            candidates.append(entry)
    for path in candidates:
        if not path:
            continue
        try:
            real = _real_realpath(path)
        except Exception:
            continue
        # Never whitelist the per-note session sandboxes or their private data.
        # Chaquopy's bundled app Python sources (xnotes_kernel.py itself, bundled modules)
        # live under .../app_python and must remain readable to the interpreter/library
        # frames; denying them broke traceback/linecache and imports in Math Studio.
        if _is_session_or_note_data(real):
            continue
        roots.add(real)
    trusted = set()
    for entry in list(sys.path):
        if not entry:
            continue
        try:
            real = _real_realpath(entry)
        except Exception:
            continue
        # Chaquopy's asset importer extracts native libs and configured packages underneath
        # AssetFinder. Runtime code may read/write there; user cells still cannot, because
        # absolute writes are only allowed for the importer frames (see _caller_is_importer).
        marker = "/chaquopy/AssetFinder"
        idx = real.find(marker)
        if idx >= 0:
            base = real[: idx + len(marker)]
            roots.add(base)
            trusted.add(base)
            # Pure-Python stdlib/packages live in Chaquopy's .imy zip archives beside
            # AssetFinder; library frames may read them, but user cells and writes may not.
            roots.add(real[:idx] + "/chaquopy")
    for key in ("config", "cache"):
        path = _INTERNAL_DIRS.get(key)
        if path:
            roots.add(path)
    if _PACKAGES_DIR:
        roots.add(_PACKAGES_DIR)
    # Matplotlib/Matplotlib font cache also reads/writes via MPLCONFIGDIR; it always points
    # at the configured engine directory, which is included above.
    _ALLOWED_READ_PREFIXES = sorted(roots)
    _TRUSTED_WRITE_PREFIXES = sorted(trusted)


def _current_session():
    sid = getattr(_guard, "session", None)
    return _SESSIONS.get(sid) if sid else None


def _mode_writes(mode) -> bool:
    if isinstance(mode, int):
        return bool(mode & (os.O_WRONLY | os.O_RDWR | os.O_CREAT | os.O_APPEND | os.O_TRUNC))
    return any(c in str(mode) for c in ("w", "a", "x", "+"))


def _allowed_internal_read(path: str) -> bool:
    try:
        real = _real_realpath(path)
    except Exception:
        return False
    for prefix in _ALLOWED_READ_PREFIXES:
        if real == prefix or real.startswith(prefix + os.sep):
            return True
    for prefix in _SYSTEM_READ_PREFIXES:
        if real == prefix or real.startswith(prefix + os.sep):
            return True
    return False


def _is_kernel_frame(frame) -> bool:
    try:
        filename = frame.f_code.co_filename
        return filename == __file__ or filename == "<cell>" and False
    except Exception:
        return False


def _trusted_code_file(filename: str) -> bool:
    """Trust is anchored to the on-disk code location, never spoofable module names."""
    if not filename or filename.startswith("<"):
        return False
    try:
        real = _real_realpath(filename)
    except Exception:
        return False
    if _PACKAGES_DIR and (real == _PACKAGES_DIR or real.startswith(_PACKAGES_DIR + os.sep)):
        return True
    for prefix in _ALLOWED_READ_PREFIXES:
        if prefix and (real == prefix or real.startswith(prefix + os.sep)):
            return True
    return False


def _trusted_frame(frame) -> bool:
    """True when ``frame`` belongs to trusted bundled/library code.

    Chaquopy loads pure-Python stdlib modules from .imy archives with virtual
    relative co_filenames such as ``stdlib/platform.py``. Those cannot be resolved
    from the sandbox cwd, so validate the imported module's absolute __file__ or
    __spec__.origin under files/chaquopy instead.
    """
    try:
        filename = frame.f_code.co_filename or ""
    except Exception:
        filename = ""
    if _trusted_code_file(filename):
        return True
    try:
        ns = frame.f_globals
        name = ns.get("__name__")
        module = sys.modules.get(name) if isinstance(name, str) and name else None
        if module is None or getattr(module, "__dict__", None) is not ns:
            return False
        candidates = []
        module_file = ns.get("__file__")
        if isinstance(module_file, str):
            candidates.append(module_file)
        spec = ns.get("__spec__")
        origin = getattr(spec, "origin", None) if spec is not None else None
        if isinstance(origin, str):
            candidates.append(origin)
        loader = ns.get("__loader__")
        archive = getattr(loader, "archive", None) if loader is not None else None
        if isinstance(archive, str):
            candidates.append(archive)
        for candidate in candidates:
            if _trusted_code_file(candidate):
                return True
    except Exception:
        return False
    return False


def _first_external_frame(start_depth: int = 2):
    try:
        frame = sys._getframe(start_depth)
    except Exception:
        return None
    depth = 0
    while frame is not None and depth < 64:
        try:
            filename = frame.f_code.co_filename
        except Exception:
            filename = ""
        if filename != __file__:
            return frame
        frame = frame.f_back
        depth += 1
    return None


def _caller_is_library() -> bool:
    """True when the immediate caller is trusted installed code (anchored by file path)."""
    frame = _first_external_frame(2)
    if frame is None:
        return False
    try:
        return _trusted_frame(frame)
    except Exception:
        return False


def _frame_is_importer(frame) -> bool:
    """True only for Chaquopy's on-disk asset importer implementation frames.

    The importer checks/creates entries under AssetFinder before Python loads them.
    Matching the importer itself (not bundled package code or the general import hook)
    keeps AssetFinder access scoped to asset extraction, not arbitrary user imports.
    """
    try:
        code = frame.f_code
        filename = (code.co_filename or "").replace("\\", "/")
    except Exception:
        return False
    try:
        module = frame.f_globals.get("__name__", "") or ""
    except Exception:
        module = ""
    if module == "java.android.importer":
        return True
    if not filename or filename.startswith("<"):
        return False
    return filename.rsplit("/", 1)[-1] == "importer.py" and "/chaquopy/AssetFinder/" in filename


def _caller_is_importer() -> bool:
    """True while Chaquopy's AssetFinder importer is extracting or locating assets."""
    frame = _first_external_frame(2)
    depth = 0
    while frame is not None and depth < 64:
        if _frame_is_importer(frame):
            return True
        frame = frame.f_back
        depth += 1
    return False


def _allowed_trusted_write(path: str) -> bool:
    try:
        real = _real_realpath(path)
    except Exception:
        return False
    for prefix in _TRUSTED_WRITE_PREFIXES:
        if real == prefix or real.startswith(prefix + os.sep):
            return True
    return False


def _safe_path(path, write: bool = False):
    """Validate a user supplied path.  Raises PermissionError on escapes."""
    if isinstance(path, int):
        return path
    try:
        raw = os.fspath(path)
    except TypeError:
        return path
    if isinstance(raw, bytes):
        raw = os.fsdecode(raw)
    # Treat both separators as path separators and reject Windows-style drive roots.
    raw = raw.replace("\\", "/")
    if len(raw) >= 2 and raw[1] == ":" and raw[0].isalpha():
        raise PermissionError("Access denied: drive-qualified paths are not allowed in the notebook sandbox")
    root = getattr(_guard, "root", None)
    if not root:
        # Fail closed: a thread/context without a session sandbox may not touch files.
        raise PermissionError("Access denied: no active notebook sandbox")

    root_real = getattr(_guard, "root_real", _real_realpath(root))
    if os.path.isabs(raw):
        # Libraries routinely canonicalise a relative path to an absolute one via
        # os.path.realpath/abspath before opening it (for example Pillow's Image.save).
        # Paths that resolve inside this session's sandbox are always in bounds.
        try:
            abs_real = _real_realpath(raw)
            common = _real_commonpath([root_real, abs_real])
        except (OSError, ValueError):
            common = ""
        if common == root_real:
            return abs_real
        # Chaquopy's asset importer stats and extracts native libraries/extractPackages into
        # its AssetFinder directory on demand. Allow reads and writes only for those importer
        # frames and only for paths inside the trusted AssetFinder tree, never user cells.
        if _caller_is_importer() and _allowed_trusted_write(raw):
            return raw
        # Library internals (Matplotlib fonts, SciPy resources) may read their own files.
        if not write and _caller_is_library() and _allowed_internal_read(raw):
            return raw
        if write and _caller_is_library():
            real = _real_realpath(raw)
            for key in ("config", "cache"):
                internal = _INTERNAL_DIRS.get(key, "")
                if internal and (real == internal or real.startswith(internal + os.sep)):
                    return raw
        raise PermissionError(
            "Access denied: path is outside the notebook sandbox; use a relative path or a sandbox path"
        )

    try:
        current = _real_realpath(_real_getcwd())
    except Exception:
        current = root_real
    if not (current == root_real or current.startswith(root_real + os.sep)):
        current = root_real
    target = _real_normpath(_real_join(current, raw))
    target_real = _real_realpath(target)
    try:
        common = _real_commonpath([root_real, target_real])
    except ValueError:
        common = ""
    if common != root_real:
        raise PermissionError("Access denied: path escapes the notebook sandbox")
    # Keep relative paths relative so scandir/glob/pathlib results stay relative and usable.
    return raw


def _guarded_open(file, mode="r", *args, **kwargs):
    path = _safe_path(file, write=_mode_writes(mode))
    if isinstance(path, int):
        return _real_builtins_open(path, mode, *args, **kwargs)
    return _real_builtins_open(path, mode, *args, **kwargs)


def _guarded_io_open(file, mode="r", *args, **kwargs):
    path = _safe_path(file, write=_mode_writes(mode))
    if isinstance(path, int):
        return _real_io_open(path, mode, *args, **kwargs)
    return _real_io_open(path, mode, *args, **kwargs)


def _guard_os_unary(real, write=True):
    def wrapped(path, *args, **kwargs):
        safe = _safe_path(path, write=write)
        return real(safe, *args, **kwargs)

    return wrapped


def _guard_os_open(path, flags, *args, **kwargs):
    write = bool(flags & (os.O_WRONLY | os.O_RDWR | os.O_CREAT | os.O_APPEND | os.O_TRUNC))
    safe = _safe_path(path, write=write)
    return _real_os_open(safe, flags, *args, **kwargs)


def _guard_rename(real):
    def wrapped(src, dst, *args, **kwargs):
        return real(_safe_path(src, write=True), _safe_path(dst, write=True), *args, **kwargs)

    return wrapped


def _guarded_makedirs(name, mode=0o777, exist_ok=False):
    safe = _safe_path(name, write=True)
    root_real = getattr(_guard, "root_real", None)
    if not root_real:
        raise PermissionError("Access denied: no active notebook sandbox")
    if isinstance(safe, int):
        return _real_makedirs(safe, mode=mode, exist_ok=exist_ok)
    if isinstance(safe, str) and os.path.isabs(safe):
        # create nested dirs without re-validating each component against the session root
        target_abs = _real_normpath(safe)
        current = os.sep
        first = True
        for part in target_abs.split(os.sep):
            if not part:
                continue
            current = (current + part) if first else _real_join(current, part)
            first = False
            try:
                _real_mkdir(current, mode)
            except FileExistsError:
                try:
                    if not stat.S_ISDIR(_real_stat(current).st_mode):
                        raise FileExistsError(current)
                except OSError:
                    raise
                if current == target_abs and not exist_ok:
                    raise
        return None
    try:
        target = _real_realpath(safe if os.path.isabs(safe) else _real_join(_real_getcwd(), safe))
        rel = os.path.relpath(target, root_real)
    except ValueError:
        raise PermissionError("Access denied: path escapes the notebook sandbox")
    current = root_real
    for part in rel.split(os.sep):
        if part in ("", "."):
            continue
        current = _real_join(current, part)
        try:
            _real_mkdir(current, mode)
        except FileExistsError:
            try:
                if not stat.S_ISDIR(_real_stat(current).st_mode):
                    raise FileExistsError(current)
            except OSError:
                raise
            if current == target and not exist_ok:
                raise
    return None


def _guarded_chdir(path):
    return _real_chdir(_safe_path(path, write=False))


def _guarded_getcwd():
    root = getattr(_guard, "root_real", None)
    if not root:
        raise PermissionError("Access denied: no active notebook sandbox")
    current = _real_realpath(_real_getcwd())
    if current == root or current.startswith(root + os.sep):
        # Return the real sandbox path, not a fictional "/sandbox" alias: libraries such
        # as Pillow pass os.path.realpath(relative_path) to open(), and that absolute
        # path must resolve to the real file inside the sandbox.
        return current
    return root


def _guarded_fileio(file, mode="r", *args, **kwargs):
    safe = _safe_path(file, write=_mode_writes(mode))
    return _real_fileio(safe, mode, *args, **kwargs)


def _guarded_import(name, globals=None, locals=None, fromlist=(), level=0):
    root = (name or "").split(".", 1)[0]
    if root in _BLOCKED_MODULES and not _caller_is_library():
        raise ImportError(f"Import of '{name}' is blocked in the notebook sandbox")
    return _real_import(name, globals, locals, fromlist, level)


def _network_policy_error(message: str) -> PermissionError:
    return PermissionError("Access denied: " + message + " (notebook network policy)")


def _network_port_ok(port) -> bool:
    try:
        return int(port) == _NETWORK_ALLOWED_PORT
    except (TypeError, ValueError):
        return False


def _public_network_ip(host, family):
    if isinstance(host, bytes):
        try:
            host = host.decode("ascii")
        except Exception:
            raise _network_policy_error("invalid network host")
    if not isinstance(host, str) or not host or "%" in host:
        raise _network_policy_error("only numeric public internet addresses are allowed")
    try:
        ip = ipaddress.ip_address(host)
    except ValueError:
        raise _network_policy_error(
            "hostname connections must be resolved by urllib, requests or socket.create_connection()"
        )
    try:
        fam = int(family)
    except Exception:
        fam = 0
    if fam == socket.AF_INET and ip.version != 4:
        raise _network_policy_error("IPv4 socket requires an IPv4 address")
    if fam == socket.AF_INET6 and ip.version != 6:
        raise _network_policy_error("IPv6 socket requires an IPv6 address")
    if ip.version == 6:
        if ip.ipv4_mapped is not None:
            ip = ip.ipv4_mapped
        elif ip.sixtofour is not None or ip.teredo is not None or any(ip in net for net in _NETWORK_NAT64):
            raise _network_policy_error("IPv6 transition/tunnel addresses are not allowed")
    if (
        not ip.is_global
        or ip.is_private
        or ip.is_loopback
        or ip.is_link_local
        or ip.is_multicast
        or ip.is_reserved
        or ip.is_unspecified
        or getattr(ip, "is_site_local", False)
    ):
        raise _network_policy_error(
            "only public internet addresses are allowed; private, loopback, link-local, multicast and reserved networks are blocked"
        )
    return ip


def _validate_network_endpoint(family, address):
    try:
        fam = int(family)
    except Exception:
        raise _network_policy_error("invalid socket family")
    if fam not in (socket.AF_INET, socket.AF_INET6):
        raise _network_policy_error("only IPv4/IPv6 internet sockets are allowed")
    if not isinstance(address, tuple) or len(address) < 2:
        raise _network_policy_error("invalid network address")
    host, port = address[0], address[1]
    if not _network_port_ok(port):
        raise _network_policy_error("only outbound HTTPS (TCP port 443) connections are allowed")
    _public_network_ip(host, fam)
    host_text = host.decode("ascii") if isinstance(host, bytes) else host
    port_int = int(port)
    if fam == socket.AF_INET:
        return (host_text, port_int)
    flow = 0
    scope = 0
    if len(address) >= 3:
        flow = address[2] or 0
    if len(address) >= 4:
        scope = address[3] or 0
    if scope:
        raise _network_policy_error("scoped link-local addresses are not allowed")
    return (host_text, port_int, int(flow), 0)


def _validate_socket_creation(family, sock_type, proto) -> None:
    try:
        fam, typ, pro = int(family), int(sock_type), int(proto)
    except Exception:
        raise _network_policy_error("invalid socket family/type")
    base_type = typ & 0xF
    if fam == socket.AF_UNIX:
        if base_type != socket.SOCK_STREAM or pro not in (-1, 0):
            raise _network_policy_error("only local in-process SOCK_STREAM socketpairs are allowed")
        return
    if fam not in (socket.AF_INET, socket.AF_INET6):
        raise _network_policy_error("only IPv4/IPv6 TCP and local socketpair sockets are allowed")
    if base_type != socket.SOCK_STREAM:
        raise _network_policy_error("only TCP stream sockets are allowed; raw/datagram/UDP sockets are blocked")
    if pro not in (-1, 0, socket.IPPROTO_TCP):
        raise _network_policy_error("only TCP sockets are allowed")


def _prepare_socket_connect(sock, address, real_getaddrinfo):
    try:
        fam = int(sock.family)
    except Exception:
        raise _network_policy_error("invalid socket family")
    if fam not in (socket.AF_INET, socket.AF_INET6):
        raise _network_policy_error("only IPv4/IPv6 internet sockets are allowed")
    if not isinstance(address, tuple) or len(address) < 2:
        raise _network_policy_error("invalid network address")
    host = address[0]
    port = address[1]
    if not _network_port_ok(port):
        raise _network_policy_error("only outbound HTTPS (TCP port 443) connections are allowed")
    host_text = host.decode("ascii", "strict") if isinstance(host, bytes) else host if isinstance(host, str) else ""
    if not host_text or "%" in host_text:
        raise _network_policy_error("invalid network host")
    numeric = False
    try:
        ipaddress.ip_address(host_text)
        numeric = True
    except ValueError:
        numeric = False
    if numeric:
        return _validate_network_endpoint(fam, address)
    infos = real_getaddrinfo(host_text, int(port), fam, socket.SOCK_STREAM, 0)
    first_error = None
    for info_family, info_type, info_proto, canonname, sockaddr in infos:
        try:
            return _validate_network_endpoint(fam, sockaddr)
        except PermissionError as exc:
            if first_error is None:
                first_error = exc
    if first_error is not None:
        raise first_error
    raise OSError("No public HTTPS address found for host")


def _network_audit_hook(event, args):
    if event == "socket.__new__":
        try:
            _validate_socket_creation(args[1], args[2], args[3])
        except PermissionError:
            raise
        except Exception:
            raise _network_policy_error("invalid socket creation")
    elif event == "socket.connect":
        try:
            sock, address = args[0], args[1]
            family = getattr(sock, "family", None)
            if family is None:
                raise _network_policy_error("invalid socket")
            _validate_network_endpoint(family, address)
        except PermissionError:
            raise
        except Exception:
            raise _network_policy_error("invalid network connection")
    elif event == "socket.bind":
        raise _network_policy_error("binding/listening sockets is blocked")
    elif event == "socket.sendto":
        raise _network_policy_error("datagram/address sends are blocked")
    elif event == "socket.sendmsg":
        raise _network_policy_error("sendmsg with ancillary data or an address is blocked")


def _deny_socket_operation(name: str):
    def wrapped(*args, **kwargs):
        raise _network_policy_error(name + " is blocked")
    return wrapped


def _install_network_guard() -> None:
    global _NETWORK_PATCHED
    if _NETWORK_PATCHED:
        return
    real_connect = socket.socket.connect
    real_connect_ex = socket.socket.connect_ex
    real_getaddrinfo = socket.getaddrinfo

    def guarded_connect(self, address):
        target = _prepare_socket_connect(self, address, real_getaddrinfo)
        return real_connect(self, target)

    def guarded_connect_ex(self, address):
        target = _prepare_socket_connect(self, address, real_getaddrinfo)
        return real_connect_ex(self, target)

    try:
        socket.socket.connect = guarded_connect
        socket.socket.connect_ex = guarded_connect_ex
    except Exception:
        pass
    for name in ("bind", "listen", "sendto", "sendmsg", "accept"):
        try:
            setattr(socket.socket, name, _deny_socket_operation(name))
        except Exception:
            pass
    try:
        def require_verified_tls(context, server_side):
            if not server_side and (
                getattr(context, "verify_mode", None) != ssl.CERT_REQUIRED
                or not getattr(context, "check_hostname", False)
            ):
                raise _network_policy_error(
                    "client TLS certificate and hostname verification must remain enabled"
                )

        def guarded_wrap_socket(self, sock, server_side=False, *args, **kwargs):
            require_verified_tls(self, server_side)
            return _real_ssl_wrap_socket(self, sock, server_side, *args, **kwargs)

        def guarded_wrap_bio(self, incoming, outgoing, server_side=False, *args, **kwargs):
            require_verified_tls(self, server_side)
            return _real_ssl_wrap_bio(self, incoming, outgoing, server_side, *args, **kwargs)

        ssl.SSLContext.wrap_socket = guarded_wrap_socket
        ssl.SSLContext.wrap_bio = guarded_wrap_bio
    except Exception:
        pass
    try:
        sys.addaudithook(_network_audit_hook)
    except Exception:
        pass
    _NETWORK_PATCHED = True


def _deny_process(*args, **kwargs):
    raise PermissionError("Starting processes is blocked in the notebook sandbox")


_PROCESS_AUDIT_EVENTS = frozenset({
    "os.system", "os.exec", "os.spawn", "os.posix_spawn", "os.fork", "os.forkpty",
    "subprocess.Popen", "pty.spawn",
})


def _process_audit_hook(event, args):
    if event in _PROCESS_AUDIT_EVENTS:
        raise PermissionError("Starting processes is blocked in the notebook sandbox")


def _install_importlib_guard() -> None:
    """Apply the same blocked-module policy to ``importlib`` helpers."""
    try:
        import importlib
        real_import_module = importlib.import_module
        real_reload = importlib.reload
    except Exception:
        return

    def guarded_import_module(name, package=None):
        root = (name or "").split(".", 1)[0]
        if root in _BLOCKED_MODULES and not _caller_is_library():
            raise ImportError(f"Import of '{name}' is blocked in the notebook sandbox")
        return real_import_module(name, package)

    def guarded_reload(module):
        name = getattr(module, "__name__", "") or ""
        root = str(name).split(".", 1)[0]
        if (root in _BLOCKED_MODULES or root == "subprocess") and not _caller_is_library():
            raise ImportError(f"Reload of '{name}' is blocked in the notebook sandbox")
        return real_reload(module)

    try:
        importlib.import_module = guarded_import_module
        importlib.reload = guarded_reload
    except Exception:
        pass


def _install_process_guard() -> None:
    """Deny process creation while keeping ``import subprocess`` usable in cells."""
    global _PROCESS_PATCHED
    if _PROCESS_PATCHED:
        return
    os_names = (
        "system", "popen", "fork", "forkpty", "execl", "execle", "execlp", "execlpe",
        "execv", "execve", "execvp", "execvpe", "spawnl", "spawnle", "spawnlp", "spawnlpe",
        "spawnv", "spawnve", "spawnvp", "spawnvpe", "posix_spawn", "posix_spawnp",
        "_execvpe", "_spawnvef",
    )
    for module in (os, sys.modules.get("posix")):
        if module is None:
            continue
        for name in os_names:
            if hasattr(module, name):
                try:
                    setattr(module, name, _deny_process)
                except Exception:
                    pass
    for name in (
        "Popen", "run", "call", "check_call", "check_output", "getoutput", "getstatusoutput",
    ):
        if hasattr(subprocess, name):
            try:
                setattr(subprocess, name, _deny_process)
            except Exception:
                pass
    posix_subprocess = getattr(subprocess, "_posixsubprocess", None) or sys.modules.get("_posixsubprocess")
    if posix_subprocess is not None and hasattr(posix_subprocess, "fork_exec"):
        try:
            posix_subprocess.fork_exec = _deny_process
        except Exception:
            pass
    if hasattr(subprocess, "_fork_exec"):
        try:
            subprocess._fork_exec = _deny_process
        except Exception:
            pass
    try:
        sys.addaudithook(_process_audit_hook)
    except Exception:
        pass
    _PROCESS_PATCHED = True


def _guard_ctypes_call(real):
    def wrapped(*args, **kwargs):
        frame = _first_external_frame(2)
        allowed = False
        if frame is not None:
            filename = ""
            try:
                filename = frame.f_code.co_filename
            except Exception:
                pass
            if filename == __file__:
                allowed = True
            else:
                try:
                    allowed = _trusted_frame(frame)
                except Exception:
                    allowed = False
        if not allowed:
            raise PermissionError("ctypes is blocked in the notebook sandbox")
        return real(*args, **kwargs)
    return wrapped


def _guard_threads() -> None:
    global _REAL_THREAD_WRAPPED
    if _REAL_THREAD_WRAPPED:
        return
    _REAL_THREAD_WRAPPED = True

    def copy_context():
        return (
            getattr(_guard, "session", None),
            getattr(_guard, "root", None),
            getattr(_guard, "root_real", None),
        )

    def apply_context(ctx):
        old = (
            getattr(_guard, "session", None),
            getattr(_guard, "root", None),
            getattr(_guard, "root_real", None),
        )
        _guard.session, _guard.root, _guard.root_real = ctx
        return old

    def restore_context(old):
        _guard.session, _guard.root, _guard.root_real = old

    def wrapped_thread_start(self):
        ctx = copy_context()
        original_run = self.run

        def run_with_sandbox(*args, **kwargs):
            old = apply_context(ctx)
            try:
                return original_run(*args, **kwargs)
            finally:
                restore_context(old)

        self.run = run_with_sandbox
        return _real_thread_start(self)

    threading.Thread.start = wrapped_thread_start

    if _real_start_new_thread is not None:
        def wrapped_start_new_thread(function, args, kwargs=None):
            ctx = copy_context()

            def run_with_sandbox(*a, **kw):
                old = apply_context(ctx)
                try:
                    return function(*a, **kw)
                finally:
                    restore_context(old)

            if kwargs is None:
                return _real_start_new_thread(run_with_sandbox, args)
            return _real_start_new_thread(run_with_sandbox, args, kwargs)

        try:
            import _thread
            _thread.start_new_thread = wrapped_start_new_thread
        except Exception:
            pass


def _install_guard() -> None:
    global _PATCHED
    if _PATCHED:
        return
    _collect_allowed_read_prefixes()
    builtins.open = _guarded_open
    builtins.__import__ = _guarded_import
    _install_importlib_guard()
    io.open = _guarded_io_open
    try:
        import _io
        _io.FileIO = _guarded_fileio
    except Exception:
        pass
    io.FileIO = _guarded_fileio
    os.open = _guard_os_open
    os.listdir = _guard_os_unary(_real_listdir, write=False)
    os.scandir = _guard_os_unary(_real_scandir, write=False)
    os.mkdir = _guard_os_unary(_real_mkdir, write=True)
    os.makedirs = _guarded_makedirs
    os.remove = _guard_os_unary(_real_remove, write=True)
    os.unlink = _guard_os_unary(_real_unlink, write=True)
    os.rmdir = _guard_os_unary(_real_rmdir, write=True)
    os.rename = _guard_rename(_real_rename)
    os.replace = _guard_rename(_real_replace)
    os.stat = _guard_os_unary(_real_stat, write=False)
    # Keep os.lstat unwrapped: posixpath.realpath() calls it internally, and our validators
    # call realpath after the guard is installed. os.stat still covers user path checks.
    os.access = _guard_os_unary(_real_access, write=False)
    os.symlink = _guard_rename(_real_symlink)
    os.link = _guard_rename(_real_link)
    os.chdir = _guarded_chdir
    os.getcwd = _guarded_getcwd
    _install_process_guard()
    try:
        import _ctypes
        if hasattr(_ctypes, "dlopen"):
            _ctypes.dlopen = _deny_process
    except Exception:
        pass
    try:
        import ctypes
        global _real_ctypes_cdll, _real_ctypes_pydll
        _real_ctypes_cdll = ctypes.CDLL
        _real_ctypes_pydll = ctypes.PyDLL
        ctypes.CDLL = _guard_ctypes_call(_real_ctypes_cdll)
        ctypes.PyDLL = _guard_ctypes_call(_real_ctypes_pydll)
        if hasattr(ctypes, "cdll"):
            ctypes.cdll._dlltype = ctypes.CDLL
        if hasattr(ctypes, "pydll"):
            ctypes.pydll._dlltype = ctypes.PyDLL
    except Exception:
        pass
    _guard_threads()
    _install_network_guard()
    _PATCHED = True


@contextlib.contextmanager
def _sandbox(session_id: str):
    session = _SESSIONS[session_id]
    root = session["root"]
    try:
        _real_makedirs(root, exist_ok=True)
    except OSError:
        pass
    root_real = _real_realpath(root)
    old_session = getattr(_guard, "session", None)
    old_root = getattr(_guard, "root", None)
    old_root_real = getattr(_guard, "root_real", None)
    previous_cwd = _real_getcwd()
    _install_guard()
    _guard.session = session_id
    _guard.root = root
    _guard.root_real = root_real
    try:
        _real_chdir(root_real)
        try:
            yield session
        finally:
            try:
                _real_chdir(previous_cwd)
            except OSError:
                pass
    finally:
        _guard.session = old_session
        _guard.root = old_root
        _guard.root_real = old_root_real


def _session(session_id: str, root: str):
    s = _SESSIONS.get(session_id)
    if s is None:
        s = {
            "id": session_id,
            "root": root,
            "ns": {},
            "count": 0,
            "thread_id": None,
            "running": False,
            "created": time.time(),
            "last_used": time.time(),
        }
        _SESSIONS[session_id] = s
    elif root and s["root"] != root:
        s["root"] = root
    return s


def _json_value(value):
    if value is None or isinstance(value, (bool, str)):
        return value
    if isinstance(value, int):
        return value if abs(value) < 10**18 else str(value)
    if isinstance(value, float):
        if value != value or value in (float("inf"), float("-inf")):
            return str(value)
        return value
    if isinstance(value, complex):
        return str(value)
    try:
        # numpy scalar
        item = getattr(value, "item", None)
        if callable(item) and not isinstance(value, (bytes, bytearray)):
            converted = item()
            if converted is not value and isinstance(converted, (int, float, bool, str, type(None))):
                return _json_value(converted)
    except Exception:
        pass
    text = str(value)
    return text if len(text) <= 400 else text[:400] + "…"


def _truncate(text: str, limit: int = _MAX_TEXT) -> str:
    if len(text) <= limit:
        return text
    return text[:limit] + f"\n… output truncated ({len(text) - limit} characters hidden)"

def _emit_table(outputs: list, columns: list, rows: list, total_rows: int) -> None:
    if len(outputs) >= _MAX_OUTPUTS:
        return
    outputs.append({
        "type": "table",
        "columns": [str(c) for c in columns],
        "rows": rows,
        "totalRows": int(total_rows),
    })


def _coord_label(index: int, dims) -> str:
    coords = []
    rem = int(index)
    for i in range(len(dims) - 1, -1, -1):
        d = max(1, int(dims[i]))
        coords.append(rem % d)
        rem //= d
    coords.reverse()
    return "(" + ", ".join(str(c) for c in coords) + ")"


def _flatten_tensor(nested, ndim: int, max_rows: int, max_cols: int):
    rows = []

    def visit(node, depth: int) -> None:
        if len(rows) >= max_rows:
            return
        if depth <= 1:
            if isinstance(node, (list, tuple)):
                rows.append(list(node)[:max_cols])
            else:
                rows.append([node])
            return
        if isinstance(node, (list, tuple)):
            for child in node:
                if len(rows) >= max_rows:
                    break
                visit(child, depth - 1)
        else:
            rows.append([node])

    visit(nested, ndim)
    return rows


def _array_table(result, outputs: list) -> bool:
    """NumPy-style arrays (including tensors): vectors, matrices and N-D arrays as tables."""
    try:
        shape = tuple(int(x) for x in getattr(result, "shape", ()))
    except Exception:
        return False
    if not shape:
        try:
            val = result.item()
        except Exception:
            val = result
        if len(outputs) < _MAX_OUTPUTS:
            outputs.append({"type": "text", "text": _truncate(str(_json_value(val)), 10000), "result": True})
        return True
    if any(d <= 0 for d in shape):
        _emit_table(outputs, ["value"], [], 0)
        return True
    try:
        if len(shape) == 1:
            total = shape[0]
            n = min(total, _MAX_TABLE_ROWS)
            try:
                vals = result[:n].tolist()
            except Exception:
                vals = result.tolist()[:n]
            _emit_table(outputs, ["value"], [[_json_value(v)] for v in vals], total)
            return True
        if len(shape) == 2:
            total_rows = shape[0]
            nrows = min(total_rows, _MAX_TABLE_ROWS)
            ncols = min(shape[1], _MAX_TABLE_COLS)
            try:
                data = result[:nrows, :ncols].tolist()
            except Exception:
                data = [list(row)[:ncols] for row in result.tolist()[:nrows]]
            rows = [[_json_value(v) for v in row] for row in data]
            _emit_table(outputs, [str(i) for i in range(ncols)], rows, total_rows)
            return True
        # 3+ dimensions: each row is the last axis, labelled by its leading coordinates.
        last = shape[-1]
        leading = shape[:-1]
        total_rows = 1
        for d in leading:
            total_rows *= d
        nrows = min(total_rows, _MAX_TABLE_ROWS)
        ncols = min(last, _MAX_TABLE_COLS)
        data = None
        reshape = getattr(result, "reshape", None)
        if callable(reshape):
            try:
                reshaped = reshape(total_rows, last)
                try:
                    chunk = reshaped[:nrows, :ncols]
                except Exception:
                    chunk = reshaped[:nrows]
                data = [list(row)[:ncols] for row in chunk.tolist()]
            except Exception:
                data = None
        if data is None:
            if total_rows * last > 200000:
                return False
            data = _flatten_tensor(result.tolist(), len(shape), nrows, ncols)
        rows = [[_coord_label(i, leading)] + [_json_value(v) for v in row] for i, row in enumerate(data)]
        columns = ["index"] + [str(i) for i in range(ncols)]
        _emit_table(outputs, columns, rows, total_rows)
        return True
    except Exception:
        return False


def _seq_shape(value):
    if not isinstance(value, (list, tuple)):
        return ()
    if not value:
        return (0,)
    shapes = [_seq_shape(v) for v in value]
    first = shapes[0]
    if all(s == first for s in shapes):
        return (len(value),) + first
    return None


def _sequence_table(result, outputs: list) -> bool:
    """Python built-in containers (list/tuple/dict/set/range) as tables."""
    if isinstance(result, dict):
        items = list(result.items())
        if not items:
            return False
        n = min(len(items), _MAX_TABLE_ROWS)
        rows = [[_json_value(k), _json_value(v)] for k, v in items[:n]]
        _emit_table(outputs, ["key", "value"], rows, len(items))
        return True
    if isinstance(result, (set, frozenset)):
        items = list(result)
        try:
            items = sorted(items)
        except Exception:
            pass
        if not items:
            return False
        n = min(len(items), _MAX_TABLE_ROWS)
        _emit_table(outputs, ["value"], [[_json_value(v)] for v in items[:n]], len(items))
        return True
    if isinstance(result, range):
        total = len(result)
        if total <= 0:
            return False
        n = min(total, _MAX_TABLE_ROWS)
        _emit_table(outputs, ["value"], [[_json_value(v)] for v in result[:n]], total)
        return True
    if not isinstance(result, (list, tuple)):
        return False
    if not result:
        return False
    if all(isinstance(x, dict) for x in result):
        keys = []
        seen = set()
        for row in result:
            for k in row.keys():
                if k not in seen:
                    seen.add(k)
                    keys.append(k)
        keys = keys[:_MAX_TABLE_COLS]
        if not keys:
            return False
        total = len(result)
        n = min(total, _MAX_TABLE_ROWS)
        rows = [[_json_value(row[k]) if k in row else "" for k in keys] for row in result[:n]]
        _emit_table(outputs, [str(k) for k in keys], rows, total)
        return True
    shape = _seq_shape(result)
    if shape is not None and len(shape) >= 2:
        if shape[-1] <= 0:
            return False
        if len(shape) == 2:
            total_rows = shape[0]
            nrows = min(total_rows, _MAX_TABLE_ROWS)
            ncols = min(shape[1], _MAX_TABLE_COLS)
            rows = [[_json_value(v) for v in list(row)[:ncols]] for row in result[:nrows]]
            _emit_table(outputs, [str(i) for i in range(ncols)], rows, total_rows)
            return True
        last = shape[-1]
        leading = shape[:-1]
        total_rows = 1
        for d in leading:
            total_rows *= d
        nrows = min(total_rows, _MAX_TABLE_ROWS)
        ncols = min(last, _MAX_TABLE_COLS)
        data = _flatten_tensor(result, len(shape), nrows, ncols)
        rows = [[_coord_label(i, leading)] + [_json_value(v) for v in row] for i, row in enumerate(data)]
        _emit_table(outputs, ["index"] + [str(i) for i in range(ncols)], rows, total_rows)
        return True
    # A ragged list of rows still fits a table, padded with empty cells.
    if all(isinstance(x, (list, tuple)) for x in result):
        total_rows = len(result)
        nrows = min(total_rows, _MAX_TABLE_ROWS)
        max_cols = max(len(x) for x in result)
        if max_cols <= 0:
            return False
        ncols = min(max_cols, _MAX_TABLE_COLS)
        rows = []
        for row in result[:nrows]:
            vals = [_json_value(v) for v in list(row)[:ncols]]
            vals.extend([""] * (ncols - len(vals)))
            rows.append(vals)
        _emit_table(outputs, [str(i) for i in range(ncols)], rows, total_rows)
        return True
    total = len(result)
    n = min(total, _MAX_TABLE_ROWS)
    _emit_table(outputs, ["value"], [[_json_value(v)] for v in result[:n]], total)
    return True




def _capture_figures(outputs: list) -> None:
    plt = sys.modules.get("matplotlib.pyplot")
    if plt is None:
        return
    try:
        nums = list(plt.get_fignums())
    except Exception:
        return
    for num in nums:
        if len(outputs) >= _MAX_OUTPUTS:
            break
        try:
            fig = plt.figure(num)
            buf = io.BytesIO()
            dpi = 180
            fig.savefig(buf, format="png", dpi=dpi, bbox_inches="tight", facecolor=fig.get_facecolor())
            data = buf.getvalue()
            width = fig.get_figwidth() * dpi
            height = fig.get_figheight() * dpi
            outputs.append({
                "type": "image",
                "mime": "image/png",
                "data": base64.b64encode(data).decode("ascii"),
                "width": int(width),
                "height": int(height),
                "source": "matplotlib",
            })
        except Exception:
            pass
        finally:
            try:
                plt.close(num)
            except Exception:
                pass


def _result_outputs(result, outputs: list) -> None:
    if result is None or len(outputs) >= _MAX_OUTPUTS:
        return
    module = type(result).__module__ or ""
    # SymPy expression -> LaTeX + plain text.
    if module.split(".", 1)[0] == "sympy" or type(result).__name__ in ("Basic", "Expr", "Symbol", "Integer", "Float", "Rational"):
        try:
            sympy = sys.modules.get("sympy")
            if sympy is not None and isinstance(result, sympy.Basic):
                outputs.append({
                    "type": "latex",
                    "latex": sympy.latex(result),
                    "text": _truncate(str(result), 4000),
                })
                return
        except Exception:
            pass

    # Headless Matplotlib figure as the final expression.
    if module.startswith("matplotlib.figure") or hasattr(result, "savefig") and module.startswith("matplotlib"):
        try:
            plt = sys.modules.get("matplotlib.pyplot")
            if plt is not None:
                _capture_figures(outputs)
            return
        except Exception:
            pass

    # Pillow images -> PNG.
    if module.startswith("PIL") and hasattr(result, "save") and hasattr(result, "size"):
        try:
            buf = io.BytesIO()
            result.save(buf, format="PNG")
            outputs.append({
                "type": "image",
                "mime": "image/png",
                "data": base64.b64encode(buf.getvalue()).decode("ascii"),
                "width": int(getattr(result, "width", 0) or 0),
                "height": int(getattr(result, "height", 0) or 0),
                "source": "pillow",
            })
            return
        except Exception:
            pass

    # Polars DataFrame/Series -> table preview (capped at 50 rows).
    if module.startswith("polars"):
        try:
            if hasattr(result, "columns") and hasattr(result, "to_dicts"):
                columns = [str(c) for c in result.columns]
                total = int(result.height) if hasattr(result, "height") else None
                records = result.head(_MAX_TABLE_ROWS).to_dicts()
                rows = [[_json_value(r.get(c)) for c in result.columns] for r in records]
                outputs.append({
                    "type": "table",
                    "columns": columns,
                    "rows": rows,
                    "totalRows": total if total is not None else len(rows),
                })
                return
            if hasattr(result, "to_list") and hasattr(result, "name"):
                values = result.head(_MAX_TABLE_ROWS).to_list()
                outputs.append({
                    "type": "table",
                    "columns": [str(result.name)],
                    "rows": [[_json_value(v)] for v in values],
                    "totalRows": len(result),
                })
                return
        except Exception:
            pass

    # A generic table-like object (pandas-like), kept defensive.
    if hasattr(result, "columns") and hasattr(result, "head") and hasattr(result, "to_dict"):
        try:
            frame = result.head(_MAX_TABLE_ROWS)
            columns = [str(c) for c in list(frame.columns)]
            rows = [[_json_value(v) for v in row] for row in frame.values.tolist()]
            outputs.append({
                "type": "table",
                "columns": columns,
                "rows": rows,
                "totalRows": int(getattr(result, "__len__", lambda: len(rows))()),
            })
            return
        except Exception:
            pass

    # Rich repr helpers (IPython-style Markdown / PNG objects).
    try:
        md_fn = getattr(result, "_repr_markdown_", None)
        if callable(md_fn):
            md = md_fn()
            if isinstance(md, (bytes, bytearray)):
                md = md.decode("utf-8", "replace")
            if isinstance(md, str) and md.strip():
                if len(outputs) < _MAX_OUTPUTS:
                    outputs.append({"type": "markdown", "text": _truncate(md, 20000)})
                return
    except Exception:
        pass
    try:
        png_fn = getattr(result, "_repr_png_", None)
        if callable(png_fn):
            png = png_fn()
            raw = None
            if isinstance(png, (bytes, bytearray)):
                raw = bytes(png)
            elif isinstance(png, str):
                raw = base64.b64decode(png)
            if raw and len(outputs) < _MAX_OUTPUTS:
                outputs.append({
                    "type": "image",
                    "mime": "image/png",
                    "data": base64.b64encode(raw).decode("ascii"),
                    "width": 0,
                    "height": 0,
                    "source": "repr",
                })
                return
    except Exception:
        pass

    # NumPy arrays, tensors and array-like objects become vector/matrix/tensor tables.
    if hasattr(result, "shape") and hasattr(result, "tolist"):
        try:
            if _array_table(result, outputs):
                return
        except Exception:
            pass

    # Python built-in containers (lists, tuples, dicts, sets, ranges) become tables.
    try:
        if _sequence_table(result, outputs):
            return
    except Exception:
        pass

    # Everything else displays as text.
    text = _truncate(str(result), 10000)
    outputs.append({"type": "text", "text": text, "result": True})


def display(value) -> None:
    """Jupyter-style display(): render one rich object without ending the cell."""
    if _ACTIVE_OUTPUTS is not None and value is not None:
        _result_outputs(value, _ACTIVE_OUTPUTS)


def _summarise(value) -> dict:
    tname = type(value).__name__
    module = type(value).__module__ or ""
    info = {"type": tname, "module": module}
    try:
        if hasattr(value, "shape"):
            shape = getattr(value, "shape")
            if isinstance(shape, tuple):
                info["shape"] = "×".join(str(int(x)) for x in shape if isinstance(x, (int, float)))
                if not info["shape"]:
                    info["shape"] = "()"
        elif hasattr(value, "__len__") and not isinstance(value, (str, bytes)):
            info["shape"] = f"len {len(value)}"
        if module.startswith("polars") and hasattr(value, "height") and hasattr(value, "width"):
            info["shape"] = f"{value.height}×{value.width}"
        if isinstance(value, (int, float, complex, bool, str)):
            preview = repr(value)
        elif module.startswith("sympy"):
            preview = str(value)
        elif hasattr(value, "shape"):
            preview = "array"
        elif isinstance(value, (list, tuple, dict, set)):
            preview = repr(value)
        else:
            preview = str(value)
        preview = preview.replace("\n", " ")
        if len(preview) > 64:
            preview = preview[:63] + "…"
        info["preview"] = preview
    except Exception:
        info["preview"] = ""
    return info


def _variables(ns: dict) -> list:
    out = []
    skip = (types.ModuleType, types.FunctionType, types.BuiltinFunctionType, types.MethodType)
    for name, value in ns.items():
        if name.startswith("_") or name in ("In", "Out"):
            continue
        if isinstance(value, skip) or isinstance(value, type):
            continue
        out.append({"name": name, **_summarise(value)})
        if len(out) >= _MAX_VARIABLES:
            break
    out.sort(key=lambda v: v["name"].lower())
    return out


def _error_payload(exc: BaseException, count: int, tb: str) -> dict:
    return {
        "ok": False,
        "execCount": count,
        "error": f"{type(exc).__name__}: {exc}",
        "errorType": type(exc).__name__,
        "traceback": _truncate(tb, 16000),
        "stdout": "",
        "stderr": "",
        "outputs": [],
        "variables": [],
    }


def _filter_noop_magics(code: str) -> str:
    lines = code.splitlines()
    out = []
    changed = False
    for line in lines:
        stripped = line.strip()
        if stripped.startswith("%matplotlib") or stripped.startswith("%config InlineBackend"):
            out.append("pass")
            changed = True
        else:
            out.append(line)
    return "\n".join(out) if changed else code


def _run_line_magic(session: dict, raw: str, stdout) -> bool:
    stripped = raw.strip()
    if not stripped.startswith("%") or "\n" in stripped or stripped.startswith("%%"):
        return False
    body = stripped[1:].strip()
    cmd, _, arg = body.partition(" ")
    arg = arg.strip()
    ns = session["ns"]
    if cmd in ("matplotlib", "config"):
        return True
    if cmd == "pwd":
        stdout.write(os.getcwd() + "\n")
        return True
    if cmd == "ls":
        target = arg or "."
        entries = []
        try:
            with os.scandir(target) as it:
                for entry in it:
                    try:
                        size = entry.stat().st_size if entry.is_file() else 0
                    except Exception:
                        size = 0
                    entries.append((entry.name, size, entry.is_dir()))
        except Exception as exc:
            stdout.write(f"{type(exc).__name__}: {exc}\n")
            return True
        for name, size, is_dir in sorted(entries, key=lambda x: x[0].lower()):
            if is_dir:
                stdout.write(name + "/\n")
            else:
                stdout.write(f"{name}\t{size} B\n")
        return True
    if cmd == "who":
        names = sorted(k for k in ns if not k.startswith("_") and k not in ("In", "Out"))
        stdout.write("  ".join(names) + ("\n" if names else "No variables.\n"))
        return True
    if cmd == "whos":
        rows = []
        for k in sorted(ns):
            if k.startswith("_") or k in ("In", "Out"):
                continue
            v = ns[k]
            if isinstance(v, (types.ModuleType, types.FunctionType, types.BuiltinFunctionType, types.MethodType)) or isinstance(v, type):
                continue
            info = _summarise(v)
            shape = (" " + info["shape"]) if info.get("shape") else ""
            rows.append(f"{k:16} {info['type']:14}{shape}  {info.get('preview', '')}")
        stdout.write("\n".join(rows) + ("\n" if rows else "No variables.\n"))
        return True
    if cmd == "reset":
        ns.clear()
        ns["__name__"] = "__main__"
        ns["__doc__"] = None
        ns["__package__"] = None
        ns["display"] = display
        stdout.write("Namespace reset.\n")
        return True
    if cmd == "pip":
        stdout.write("Use the Packages screen in the Python Notebook to install, update or remove trusted packages.\n")
        return True
    if cmd == "version":
        stdout.write("Python " + ".".join(str(x) for x in sys.version_info[:3]) + "\n")
        return True
    stdout.write(f"Unknown line magic: %{cmd}\n")
    return True


def execute(session_id: str, code: str, root: str) -> str:
    """Execute one notebook cell in the logical session ``session_id``.

    Returns a JSON string consumed by ``KernelSessionRunner`` on the Kotlin side.
    """
    global _ACTIVE_OUTPUTS
    session = _session(session_id, root)
    session["last_used"] = time.time()
    session["count"] += 1
    count = session["count"]
    started = time.time()
    stdout = io.StringIO()
    stderr = io.StringIO()
    outputs = []

    try:
        with _sandbox(session_id):
            session["thread_id"] = threading.get_ident()
            session["running"] = True
            try:
                ns = session["ns"]
                if not ns:
                    ns["__name__"] = "__main__"
                    ns["__doc__"] = None
                    ns["__package__"] = None
                ns.setdefault("display", display)
                if _run_line_magic(session, code, stdout):
                    out_text = _truncate(stdout.getvalue())
                    return json.dumps({
                        "ok": True,
                        "execCount": count,
                        "stdout": out_text,
                        "stderr": "",
                        "outputs": outputs[:_MAX_OUTPUTS],
                        "variables": _variables(ns),
                        "durationMs": int((time.time() - started) * 1000),
                    }, ensure_ascii=False)
                code = _filter_noop_magics(code)
                try:
                    tree = ast.parse(code, "<cell>", "exec")
                except SyntaxError as exc:
                    return json.dumps(_error_payload(exc, count, traceback.format_exc(limit=3)), ensure_ascii=False)

                last_expr = None
                if tree.body and isinstance(tree.body[-1], ast.Expr):
                    last_expr = tree.body[-1].value
                    tree.body = tree.body[:-1]

                result = None
                _ACTIVE_OUTPUTS = outputs
                with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
                    if tree.body:
                        exec(compile(tree, "<cell>", "exec"), ns, ns)
                    if last_expr is not None:
                        expr = ast.Expression(body=last_expr)
                        ast.fix_missing_locations(expr)
                        result = eval(compile(expr, "<cell>", "eval"), ns, ns)
                        if result is not None:
                            ns["_"] = result
                    before_plots = len(outputs)
                    _capture_figures(outputs)
                    captured_plots = len(outputs) > before_plots
                if result is not None:
                    result_module = type(result).__module__ or ""
                    if not (captured_plots and result_module.startswith("matplotlib")):
                        _result_outputs(result, outputs)

                out_text = _truncate(stdout.getvalue())
                err_text = _truncate(stderr.getvalue())
                return json.dumps({
                    "ok": True,
                    "execCount": count,
                    "stdout": out_text,
                    "stderr": err_text,
                    "outputs": outputs[:_MAX_OUTPUTS],
                    "variables": _variables(ns),
                    "durationMs": int((time.time() - started) * 1000),
                }, ensure_ascii=False)
            except BaseException as exc:
                _capture_figures(outputs)
                payload = _error_payload(exc, count, traceback.format_exc(limit=12))
                payload["stdout"] = _truncate(stdout.getvalue())
                payload["stderr"] = _truncate(stderr.getvalue())
                payload["outputs"] = outputs[:_MAX_OUTPUTS]
                payload["variables"] = _variables(session["ns"])
                payload["durationMs"] = int((time.time() - started) * 1000)
                return json.dumps(payload, ensure_ascii=False)
            finally:
                _ACTIVE_OUTPUTS = None
                session["running"] = False
                session["thread_id"] = None
                try:
                    gc.collect(0)
                except Exception:
                    pass
    except BaseException as exc:
        # Guard setup / JSON serialisation failures.
        try:
            return json.dumps(_error_payload(exc, count, traceback.format_exc(limit=6)), ensure_ascii=False)
        except Exception:
            return json.dumps({"ok": False, "execCount": count, "error": str(exc), "outputs": [], "variables": []})

def cancel(session_id: str) -> bool:
    """Raise KeyboardInterrupt in the Python thread currently executing ``session_id``."""
    session = _SESSIONS.get(session_id)
    if not session or not session.get("running"):
        return False
    tid = session.get("thread_id")
    if not tid or tid == threading.get_ident():
        return False
    try:
        import ctypes

        pystate = ctypes.pythonapi.PyThreadState_SetAsyncExc
        pystate.argtypes = [ctypes.c_ulong, ctypes.py_object]
        pystate.restype = ctypes.c_int
        res = pystate(ctypes.c_ulong(tid), ctypes.py_object(KeyboardInterrupt))
        if res > 1:
            pystate(ctypes.c_ulong(tid), ctypes.py_object(None))
            return False
        return res == 1
    except Exception:
        return False


def reset_session(session_id: str, root: str = "") -> str:
    s = _SESSIONS.get(session_id)
    if s is not None:
        s["ns"] = {}
        s["count"] = 0
        # Remove session-owned files but keep the directory for reimports? The Kotlin
        # side owns the directory; only cached variables are dropped here.
        if root:
            s["root"] = root
    try:
        gc.collect()
    except Exception:
        pass
    return json.dumps({"ok": True})


def drop_session(session_id: str) -> str:
    s = _SESSIONS.pop(session_id, None)
    if s is not None:
        s["ns"].clear()
    _close_all_figures()
    gc.collect()
    return json.dumps({"ok": True, "remaining": len(_SESSIONS)})


def _close_all_figures() -> None:
    try:
        plt = sys.modules.get("matplotlib.pyplot")
        if plt is not None:
            plt.close("all")
    except Exception:
        pass


def _rss_kb() -> int:
    try:
        with _real_builtins_open("/proc/self/statm", "r") as f:
            parts = f.read().split()
        if len(parts) > 1:
            return int(parts[1]) * os.sysconf("SC_PAGE_SIZE") // 1024
    except Exception:
        pass
    return 0


def _async_raise(tid: int, exc_type, message: str = "") -> bool:
    """Schedule an exception in another Python thread (used for Cancel and memory guard)."""
    try:
        import ctypes

        pystate = ctypes.pythonapi.PyThreadState_SetAsyncExc
        pystate.argtypes = [ctypes.c_ulong, ctypes.py_object]
        pystate.restype = ctypes.c_int
        exc = exc_type(message) if message else exc_type()
        res = pystate(ctypes.c_ulong(tid), ctypes.py_object(exc))
        if res > 1:
            pystate(ctypes.c_ulong(tid), ctypes.py_object(None))
            return False
        return res == 1
    except Exception:
        return False


def _write_worker_exit_marker(reason: str) -> None:
    config = _INTERNAL_DIRS.get("config", "")
    if not config:
        return
    try:
        with _real_builtins_open(os.path.join(config, "worker_exit_reason"), "w") as fh:
            fh.write(reason[:200])
    except Exception:
        pass


def _memory_monitor_loop() -> None:
    """Soft MemoryError injection + hard process exit while a notebook cell is running."""
    while True:
        time.sleep(0.25)
        soft = _MEMORY_SOFT_KB
        hard = _MEMORY_HARD_KB
        if soft <= 0:
            continue
        running = [session for session in list(_SESSIONS.values()) if session.get("running")]
        if not running:
            continue
        rss = _rss_kb()
        if rss <= 0:
            continue
        if hard > 0 and rss >= hard:
            _write_worker_exit_marker(
                "Python memory limit exceeded (%d MB used, hard limit %d MB)" % (rss // 1024, hard // 1024)
            )
            _real_os_exit(137)
        if rss >= soft:
            now = time.time()
            message = (
                "Notebook memory limit exceeded (%d MB used, soft limit %d MB). "
                "Free variables or split the cell; the worker will be stopped at the hard limit."
                % (rss // 1024, soft // 1024)
            )
            for session in running:
                tid = session.get("thread_id")
                if not tid or tid == threading.get_ident():
                    continue
                if now - session.get("_memory_warn_at", 0.0) < 1.0:
                    continue
                if _async_raise(tid, MemoryError, message):
                    session["_memory_warn_at"] = now


def set_memory_limit_mb(soft_mb: int, hard_mb: int = 0) -> str:
    """Called by the Android worker service after boot; limits apply only while a cell runs."""
    global _MEMORY_SOFT_KB, _MEMORY_HARD_KB, _MEMORY_MONITOR_STARTED
    try:
        soft = int(soft_mb)
        hard = int(hard_mb)
    except Exception:
        return json.dumps({"ok": False, "error": "invalid memory limits"})
    _MEMORY_SOFT_KB = max(32, soft) * 1024
    _MEMORY_HARD_KB = max(64, hard) * 1024
    _MEMORY_SOFT_KB = min(_MEMORY_SOFT_KB, _MEMORY_HARD_KB)
    config = _INTERNAL_DIRS.get("config", "")
    if config:
        try:
            _real_remove(os.path.join(config, "worker_exit_reason"))
        except Exception:
            pass
    if not _MEMORY_MONITOR_STARTED:
        _MEMORY_MONITOR_STARTED = True
        if _real_start_new_thread is not None:
            _real_start_new_thread(_memory_monitor_loop, ())
        else:
            threading.Thread(target=_memory_monitor_loop, name="xnotes-memory-monitor", daemon=True).start()
    return json.dumps({
        "ok": True,
        "softMb": _MEMORY_SOFT_KB // 1024,
        "hardMb": _MEMORY_HARD_KB // 1024,
    })


def memory_info() -> str:
    variables = 0
    for s in _SESSIONS.values():
        variables += len(s.get("ns", {}))
    return json.dumps({
        "sessions": len(_SESSIONS),
        "variables": variables,
        "rssKb": _rss_kb(),
        "objects": len(gc.get_objects()),
        "pythonVersion": "%d.%d.%d" % sys.version_info[:3],
        "implementation": getattr(sys.implementation, "name", "python"),
        "modules": len(sys.modules),
        "packagesDir": _PACKAGES_DIR,
    })


def info_json() -> str:
    return memory_info()


def sync_packages(packages_dir: str = "") -> str:
    """Refresh the installed-package path and evict modules being replaced."""
    global _PACKAGES_DIR
    old = _PACKAGES_DIR
    _sync_packages_dir(packages_dir)
    # Drop cached modules that live in the managed package directory so an install,
    # update or uninstall takes effect on the next import without restarting the VM.
    for name, mod in list(sys.modules.items()):
        if name == "xnotes_kernel":
            continue
        file = getattr(mod, "__file__", "") or ""
        if not isinstance(file, str) or not file:
            continue
        if (old and file.startswith(old + os.sep)) or (_PACKAGES_DIR and file.startswith(_PACKAGES_DIR + os.sep)):
            sys.modules.pop(name, None)
    try:
        import importlib

        importlib.invalidate_caches()
    except Exception:
        pass
    _collect_allowed_read_prefixes()
    return json.dumps({"ok": True, "packagesDir": _PACKAGES_DIR})


def _trim_process_heap() -> None:
    try:
        import ctypes

        libc = ctypes.CDLL(None)
        trim = getattr(libc, "malloc_trim", None)
        if trim is not None:
            trim.argtypes = [ctypes.c_size_t]
            trim.restype = ctypes.c_int
            trim(0)
    except Exception:
        pass


def shutdown_all() -> str:
    global _ACTIVE_OUTPUTS
    _ACTIVE_OUTPUTS = None
    _close_all_figures()
    for s in list(_SESSIONS.values()):
        try:
            s["ns"].clear()
        except Exception:
            pass
    _SESSIONS.clear()
    # Drop third-party, bundled scientific and managed-package modules so all their memory
    # can be reclaimed and the next start cold-loads only what a cell actually imports.
    keep = {"xnotes_kernel"}
    for name, mod in list(sys.modules.items()):
        if name in keep or name in sys.builtin_module_names:
            continue
        root = name.split(".", 1)[0]
        file = getattr(mod, "__file__", "") or ""
        managed = bool(_PACKAGES_DIR) and isinstance(file, str) and file.startswith(_PACKAGES_DIR + os.sep)
        bundled = isinstance(file, str) and (
            "/AssetFinder/requirements/" in file
            or (root in ("polars", "manim", "manim_physics", "qiskit", "qiskit_aer") and "/AssetFinder/app/" in file)
        )
        if root in ("matplotlib", "mpl_toolkits", "sympy", "scipy", "numpy", "PIL", "polars", "manim", "manim_physics", "qiskit", "qiskit_aer", "pandas") or managed or bundled:
            sys.modules.pop(name, None)
    try:
        import linecache
        import importlib

        linecache.clearcache()
        importlib.invalidate_caches()
    except Exception:
        pass
    gc.collect()
    gc.collect()
    _trim_process_heap()
    return json.dumps({"ok": True, "rssKb": _rss_kb()})
