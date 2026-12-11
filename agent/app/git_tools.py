import difflib
import os
import re
import subprocess
import time
from dataclasses import dataclass, field
from pathlib import Path

from .schemas import Citation, Compare, Design, History, Read, Search

JAVA_ROOTS = (
    "Prototipo/src/main/java/pe/uni/seccioncritica",
    "Prototipo/src/test/java/pe/uni/seccioncritica",
)
DESIGN_PATHS = {
    "dependencies": ("Prototipo/pom.xml", "docs/tecnica/analisis-dependencias.md"),
    "contracts": (
        "docs/tecnica/contratos-matricula-y-concurrencia.md",
        "Prototipo/src/main/resources/schema.sql",
    ),
}
EXACT_PATHS = frozenset(path for paths in DESIGN_PATHS.values() for path in paths)
JAVA_PATH = re.compile(
    r"(?:Prototipo/src/(?:main|test)/java/pe/uni/seccioncritica/)"
    r"(?:[A-Za-z][A-Za-z0-9_]*/)*[A-Za-z][A-Za-z0-9_]*\.java"
)
PRIVATE_PATH = re.compile(r"(?:secret|credential|api[_-]?key|token|fixture)", re.IGNORECASE)
PRIVATE_CONTENT = re.compile(
    r"-----BEGIN [A-Z ]*PRIVATE KEY-----|\b(?:sk-(?:proj-)?[\w-]{20,}|gh[pousr]_[\w]{20,}"
    r"|AKIA[A-Z0-9]{16})\b|\b(?:password|secret|api[_-]?key|token)\b\s*[:=]\s*"
    r"""["'][^"'\r\n]{8,}["']""",
    re.IGNORECASE,
)
REVISION = re.compile(r"(?:HEAD|[a-fA-F0-9]{7,40})")
MAX_LINES = 40
MAX_BLOB_BYTES = 128 * 1024
MAX_SNIPPET_CHARS = 4000
MAX_COMPARISON_LINES = 2000


class GitError(Exception):
    pass


class InvalidRevision(GitError):
    pass


@dataclass(frozen=True)
class Snippet:
    citation: Citation
    text: str


@dataclass
class Observation:
    message: str
    snippets: list[Snippet] = field(default_factory=list)


def path_allowed(path: str) -> bool:
    return path in EXACT_PATHS or bool(
        len(path) <= 240 and JAVA_PATH.fullmatch(path) and not PRIVATE_PATH.search(path)
    )


class Repository:
    def __init__(self, root: Path, authorized_ref: str, deadline: float):
        self.root = root.resolve()
        self.deadline = deadline
        self.env = {
            key: value for key, value in os.environ.items()
            if not key.upper().startswith("GIT_") and key.upper() not in {"ARCH_API_KEY", "ARCH_REVIEW_TOKEN"}
        }
        self.env.update(
            GIT_OPTIONAL_LOCKS="0",
            GIT_NO_REPLACE_OBJECTS="1",
            GIT_NO_LAZY_FETCH="1",
            GIT_TERMINAL_PROMPT="0",
        )
        self.authorized_sha = self._resolve(authorized_ref)
        self.authorized = {self.authorized_sha}
        self.blobs: dict[tuple[str, str], list[str]] = {}

    def _git(self, *args: str, allow_no_match: bool = False) -> str:
        remaining = self.deadline - time.monotonic()
        if remaining <= 0:
            raise TimeoutError
        try:
            result = subprocess.run(
                ["git", "-c", f"safe.directory={self.root.as_posix()}",
                 "--no-pager", "--literal-pathspecs", *args],
                cwd=self.root,
                env=self.env,
                stdin=subprocess.DEVNULL,
                stdout=subprocess.PIPE,
                stderr=subprocess.DEVNULL,
                timeout=min(4, remaining),
                check=False,
            )
        except subprocess.TimeoutExpired as exc:
            raise TimeoutError from exc
        except OSError as exc:
            raise GitError("No se pudo ejecutar Git en el repositorio configurado.") from exc
        if result.returncode == 1 and allow_no_match:
            return ""
        if result.returncode:
            raise GitError("Git no pudo completar la lectura solicitada.")
        return result.stdout.decode("utf-8", errors="replace")

    def _resolve(self, revision: str) -> str:
        if not REVISION.fullmatch(revision):
            raise InvalidRevision("Usa HEAD o un SHA hexadecimal de 7 a 40 caracteres.")
        try:
            sha = self._git("rev-parse", "--verify", "--end-of-options", f"{revision}^{{commit}}").strip()
        except GitError as exc:
            raise InvalidRevision("La revisión no identifica un commit disponible.") from exc
        if not re.fullmatch(r"[a-f0-9]{40}", sha):
            raise InvalidRevision("La revisión no identifica un commit SHA-1 disponible.")
        return sha

    def resolve(self, revision: str) -> str:
        sha = self.authorized_sha if revision == "HEAD" else self._resolve(revision)
        if sha not in self.authorized:
            try:
                base = self._git("merge-base", self.authorized_sha, sha).strip()
            except GitError as exc:
                raise InvalidRevision("La revisión queda fuera del historial autorizado.") from exc
            if base != sha:
                raise InvalidRevision("La revisión queda fuera del historial autorizado.")
            self.authorized.add(sha)
        return sha

    def _lines(self, sha: str, path: str) -> list[str]:
        if not path_allowed(path) or sha not in self.authorized:
            raise GitError("Ruta o revisión no autorizada.")
        key = sha, path
        if key not in self.blobs:
            entry = self._git("ls-tree", sha, "--", path)
            if not entry.startswith(("100644 blob ", "100755 blob ")):
                raise GitError("La ruta debe ser un archivo regular en la revisión solicitada.")
            ref = f"{sha}:{path}"
            size = int(self._git("cat-file", "-s", ref))
            if size > MAX_BLOB_BYTES:
                raise GitError("El archivo excede el límite de lectura.")
            content = self._git("cat-file", "blob", ref)
            if PRIVATE_CONTENT.search(content):
                raise GitError("Se omitió un archivo con posibles credenciales.")
            lines = content.split("\n")
            if lines[-1] == "":
                lines.pop()
            self.blobs[key] = lines
        return self.blobs[key]

    def read(self, sha: str, path: str, start: int, end: int) -> Snippet:
        if not 1 <= start <= end or end - start + 1 > MAX_LINES:
            raise GitError("El rango debe incluir entre 1 y 40 líneas.")
        lines = self._lines(sha, path)
        if end > len(lines):
            raise GitError("El rango supera las líneas del archivo.")
        text = "\n".join(lines[start - 1:end])
        if len(text) > MAX_SNIPPET_CHARS:
            raise GitError("El fragmento es demasiado largo. Solicita menos líneas.")
        return Snippet(Citation(sha=sha, path=path, start_line=start, end_line=end), text)

    def search(self, sha: str, symbol: str) -> Observation:
        output = self._git(
            "grep", "-n", "-I", "--no-textconv", "-F", "-m", "2", "-e", symbol,
            sha, "--", *JAVA_ROOTS, allow_no_match=True,
        )
        matches = []
        for line in output.splitlines():
            fields = line.split(":", 3)
            if len(fields) != 4:
                continue
            _, path, number, _ = fields
            if not path_allowed(path) or not number.isdecimal():
                continue
            matches.append((symbol not in Path(path).stem, path, int(number)))
        snippets = []
        for _, path, number in sorted(set(matches))[:6]:
            try:
                snippets.append(self.read(sha, path, number, number))
            except GitError:
                continue
        return Observation("Coincidencias literales de código." if snippets else "Sin coincidencias.", snippets)

    def history(self, sha: str, path: str) -> Observation:
        self._lines(sha, path)
        output = self._git("log", "-8", "--format=%H %as", sha, "--", path)
        return Observation(
            "Commits y fechas de la ruta. Lee o compara los SHA para obtener citas:\n" + output.strip()
        )

    def compare(self, sha: str, other: str, path: str) -> Observation:
        before = self._lines(other, path)
        after = self._lines(sha, path)
        if before == after:
            return Observation("La ruta tiene el mismo contenido en ambas revisiones.")
        if max(len(before), len(after)) > MAX_COMPARISON_LINES:
            raise GitError("El archivo excede el límite de líneas para comparar.")
        snippets = []
        matcher = difflib.SequenceMatcher(None, before, after)
        changes = [op for op in matcher.get_opcodes() if op[0] != "equal"]
        for _, start_old, end_old, start_new, end_new in changes[:2]:
            for revision, start, end, lines in (
                (other, start_old, end_old, before), (sha, start_new, end_new, after),
            ):
                if start != end:
                    snippets.append(self.read(revision, path, start + 1, min(end, start + 12)))
                elif lines:
                    # Una inserción o eliminación deja un lado sin líneas cambiadas.
                    nearby = min(start + 1, len(lines))
                    snippets.append(self.read(revision, path, nearby, nearby))
        return Observation(
            "Muestra anterior → analizado, hasta dos bloques. Inserciones y eliminaciones "
            "pueden incluir una línea vecina como contexto.", snippets,
        )

    def design(self, sha: str, topic: str) -> Observation:
        snippets = []
        for path in DESIGN_PATHS[topic]:
            try:
                lines = self._lines(sha, path)
                if lines:
                    snippets.append(self.read(sha, path, 1, min(25, len(lines))))
            except GitError:
                continue
        return Observation("Inicio de las fuentes de diseño disponibles. Usa read para ampliar.", snippets)

    def execute(self, sha: str, action: Search | Read | History | Compare | Design) -> Observation:
        try:
            if isinstance(action, Search):
                return self.search(sha, action.symbol)
            if isinstance(action, Read):
                target = self.resolve(action.revision) if action.revision else sha
                return Observation("Fragmento solicitado.", [
                    self.read(target, action.path, action.start_line, action.end_line)
                ])
            if isinstance(action, History):
                return self.history(sha, action.path)
            if isinstance(action, Compare):
                return self.compare(sha, self.resolve(action.other_revision), action.path)
            return self.design(sha, action.topic)
        except GitError as exc:
            return Observation(str(exc))
