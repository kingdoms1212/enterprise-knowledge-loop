#!/usr/bin/env python3
"""Core 클래스 명세서(docs/core-spec/) 생성기.

core/src/main/java/com/ekl/{common,core}/<영역>/ 아래 Java 원본을 읽어 영역마다 md 한 장과 목차 README.md를 만든다.
손으로 쓰는 설명은 없다. 계층·역할(클래스 설명 첫 문장)·주입받는 인터페이스·공개 메서드 표·트랜잭션·던지는 업무 예외·
DAO의 소유 표·Base·[고유 SQL] 수·Controller의 API 경로와 DTO를 원본에서 그대로 뽑는다.

    python core/scripts/core_spec.py          # docs/core-spec/ 다시 만들기
    python core/scripts/core_spec.py --check  # 원본과 문서가 다르면 1로 끝남(커밋 전 확인용)

표준 라이브러리만 쓴다. 자바 문법을 다 해석하지는 않고, 이 저장소의 작성 규칙(한 파일에 최상위 타입 하나, 4칸 들여쓰기,
인터페이스 + 같은 이름의 Impl 구현)에 기대어 읽는다.
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SRC = os.path.join(ROOT, "core", "src", "main", "java", "com", "ekl")
OUT = os.path.join(ROOT, "docs", "core-spec")
BUSINESS_EXCEPTIONS = {
    "BadRequestException": 400, "UnauthorizedException": 401, "ForbiddenException": 403,
    "NotFoundException": 404, "ConflictException": 409, "TooLargeException": 413,
    "UnprocessableException": 422, "TooManyRequestsException": 429, "RateLimitedException": 429,
    "UnavailableException": 503,
}
LAYERS = [("controller", "Controller"), ("flow", "flow"), ("service", "Service"), ("blo", "BLO"), ("dao", "DAO")]
READS = ("get", "list", "find", "count")  # framework/db/ServiceTransactionRule.READS
LAYER_ORDER = {"Controller": 0, "flow": 1, "Service": 2, "BLO": 3, "DAO": 4, "작업자": 5, "모델": 6}


# ---------------------------------------------------------------- 원본 읽기

def strip_code(text):
    """주석·문자열·텍스트 블록을 같은 길이의 공백으로 바꾼다(괄호 짝 맞추기용). 줄 바꿈은 그대로 둔다."""
    out, i, n = [], 0, len(text)
    while i < n:
        if text.startswith('"""', i):
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out.append(re.sub(r"[^\n]", " ", text[i:j])); i = j
        elif text[i] == '"' or text[i] == "'":
            q, j = text[i], i + 1
            while j < n and text[j] != q:
                j += 2 if text[j] == "\\" else 1
            out.append(" " * (j + 1 - i)); i = j + 1
        elif text.startswith("//", i):
            j = text.find("\n", i)
            j = n if j < 0 else j
            out.append(" " * (j - i)); i = j
        elif text.startswith("/*", i):
            j = text.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out.append(re.sub(r"[^\n]", " ", text[i:j])); i = j
        else:
            out.append(text[i]); i += 1
    return "".join(out)


def block_end(code, open_index):
    depth = 0
    for k in range(open_index, len(code)):
        if code[k] == "{":
            depth += 1
        elif code[k] == "}":
            depth -= 1
            if depth == 0:
                return k
    return len(code) - 1


def first_sentence(doc):
    if not doc:
        return ""
    text = re.sub(r"^\s*/\*\*|\*/\s*$", "", doc)
    text = " ".join(line.strip().lstrip("*").strip() for line in text.splitlines())
    text = re.sub(r"\{@(?:link|code|linkplain)\s+([^}]*)\}", lambda m: m.group(1).split("#")[-1].strip(), text)
    text = re.sub(r"<[^>]+>", "", text).strip()
    text = re.sub(r"\s*@\w+.*$", "", text)
    m = re.match(r"(.+?[.!?])(\s|$)", text)
    sentence = (m.group(1) if m else text).strip()
    return sentence.replace("|", "\\|")


def doc_before(text, index):
    """index 바로 앞(주석·어노테이션만 사이에 둔) javadoc."""
    head = text[:index]
    m = re.search(r"(/\*\*(?:(?!\*/).)*\*/)\s*((?:@[\w.]+(?:\([^)]*\))?\s*)*)$", head, re.S)
    return m.group(1) if m else ""


def annotations_before(text, index):
    head = text[:index]
    m = re.search(r"((?:\s*@[\w.]+(?:\((?:[^()]|\([^)]*\))*\))?)+)\s*$", head)
    return m.group(1) if m else ""


def split_params(params):
    parts, depth, cur = [], 0, ""
    for ch in params:
        if ch in "<(":
            depth += 1
        elif ch in ">)":
            depth -= 1
        if ch == "," and depth == 0:
            parts.append(cur); cur = ""
        else:
            cur += ch
    if cur.strip():
        parts.append(cur)
    out = []
    for p in parts:
        p = re.sub(r"@[\w.]+(\([^)]*\))?\s*", "", p).replace("final ", "").strip()
        if not p:
            continue
        typ = p.rsplit(" ", 1)[0].strip()
        out.append((typ, p.rsplit(" ", 1)[-1]))
    return out


def simple(typ):
    return re.sub(r"\b(?:[a-z]\w*\.)+(?=[A-Z])", "", typ).strip()


class JavaType:
    def __init__(self, path):
        self.path = path
        self.text = open(path, encoding="utf-8").read()
        self.code = strip_code(self.text)
        self.package = re.search(r"^package ([\w.]+);", self.text, re.M).group(1)
        m = re.search(r"^((?:public |abstract |final |sealed |non-sealed )*)(class|interface|record|enum) (\w+)"
                      r"([^{]*)\{", self.code, re.M)
        self.ok = m is not None
        if not self.ok:
            return
        self.modifiers, self.kind, self.name, tail = m.group(1), m.group(2), m.group(3), m.group(4)
        self.public = "public" in self.modifiers
        self.body_start = m.end() - 1
        self.body_end = block_end(self.code, self.body_start)
        self.doc = first_sentence(doc_before(self.text, m.start()))
        self.annotations = annotations_before(self.text, m.start())
        ext = re.search(r"\bextends ([\w.<>, ?]+?)(?:\bimplements\b|$)", tail.strip())
        imp = re.search(r"\bimplements (.+)$", tail.strip())
        self.extends = simple(ext.group(1)).strip() if ext and self.kind == "class" else ""
        self.interfaces = [simple(x).split("<")[0].strip() for x in split_top(imp.group(1))] if imp else []
        if self.kind == "interface" and ext:
            self.interfaces = [simple(x).split("<")[0].strip() for x in split_top(ext.group(1))]
        self.methods = self._methods()
        self.constructor_params = self._constructor()

    def _members(self):
        """클래스 몸통 바로 아래(들여쓰기 4칸) 메서드 선언."""
        body = self.code[self.body_start + 1:self.body_end]
        offset = self.body_start + 1
        pattern = re.compile(r"\n    ((?:(?:public|protected|private|static|final|default|abstract|synchronized)\s+)*)"
                             r"(?:<[^>]+>\s+)?([\w.<>\[\], ?]+?)\s+(\w+)\(((?:[^()]|\([^)]*\))*)\)"
                             r"(\s*throws [\w., ]+)?\s*([{;])")
        for m in pattern.finditer(body):
            if m.group(2).strip() in ("new", "return", "else", "throw"):
                continue
            start = offset + m.start() + 1
            end = offset + m.end()
            body_end = block_end(self.code, end - 1) if m.group(6) == "{" else end
            yield {
                "mods": m.group(1), "type": simple(m.group(2).strip()), "name": m.group(3),
                "params": split_params(m.group(4)), "start": start, "body": self.code[end:body_end],
                "doc": first_sentence(doc_before(self.text, start)),
                "annotations": annotations_before(self.text, start),
            }

    def _methods(self):
        out = []
        for m in self._members():
            if "private" in m["mods"] or "static" in m["mods"]:
                continue
            if self.kind == "interface" or "public" in m["mods"] or "@Override" in m["annotations"] \
                    or re.search(r"@(Get|Post|Put|Patch|Delete|Request)Mapping|@Scheduled", m["annotations"]):
                out.append(m)
        return out

    def _constructor(self):
        if self.kind != "class":
            return []
        m = re.search(r"\n    (?:public |protected )?" + self.name + r"\(((?:[^()]|\([^)]*\))*)\)\s*\{",
                      self.code[self.body_start:self.body_end])
        return split_params(m.group(1)) if m else []

    def private_bodies(self):
        return {m["name"]: m["body"] for m in self._members() if "private" in m["mods"]}


def split_top(text):
    parts, depth, cur = [], 0, ""
    for ch in text:
        if ch == "<":
            depth += 1
        elif ch == ">":
            depth -= 1
        if ch == "," and depth == 0:
            parts.append(cur); cur = ""
        else:
            cur += ch
    if cur.strip():
        parts.append(cur)
    return parts


# ---------------------------------------------------------------- 단위(인터페이스 + 구현)

def layer_of(t):
    parts = t.package.split(".")
    for key, label in LAYERS:
        if key in parts:
            return label
    if t.kind in ("record", "enum") or (t.kind == "interface" and not t.annotations):
        return "모델"
    return "작업자"


def exceptions_in(body, helpers, seen=None):
    seen = set() if seen is None else seen
    found = set(re.findall(r"new (\w+Exception)\(", body))
    for name in re.findall(r"\b(\w+)\(", body):
        if name in helpers and name not in seen:
            seen.add(name)
            found |= exceptions_in(helpers[name], helpers, seen)
    return found


def transaction_of(method, impl, layer=None, name=""):
    ann = method["annotations"] if method else ""
    m = re.search(r"@Transactional(\(([^)]*)\))?", ann)
    if not m and impl is not None:
        m = re.search(r"@Transactional(\(([^)]*)\))?", impl.annotations)
    if not m:
        if layer == "Service":
            return "규칙 (readOnly)" if name.startswith(READS) else "규칙 (쓰기)"
        return "없음"
    args = (m.group(2) or "").replace("Isolation.", "").replace(".class", "")
    args = re.sub(r"\s+", " ", args).strip()
    return "있음" + (f" ({args})" if args else "")


def build_units(types):
    by_name = {}
    for t in types:
        by_name.setdefault(t.name, []).append(t)
    impls = {}
    for t in types:
        if t.kind == "class":
            for api in t.interfaces:
                impls.setdefault(api, []).append(t)
    units = []
    used_impl = set()
    for t in types:
        layer = layer_of(t)
        if t.kind == "interface" and layer != "모델":
            impl = next((c for c in impls.get(t.name, []) if c.package == t.package or c.name == t.name + "Impl"), None)
            if impl is None and impls.get(t.name):
                impl = impls[t.name][0]
            if impl is not None:
                used_impl.add(impl.path)
            units.append({"api": t, "impl": impl, "layer": layer})
        elif t.kind == "interface" and layer == "모델" and impls.get(t.name):
            impl = impls[t.name][0]
            used_impl.add(impl.path)
            units.append({"api": t, "impl": impl, "layer": layer_of(impl) if layer_of(impl) != "모델" else "작업자"})
    for t in types:
        if t.kind == "class" and t.path not in used_impl and layer_of(t) != "모델":
            if re.search(r"@(Component|Service|Repository|RestController|Controller|Configuration)", t.annotations):
                units.append({"api": t, "impl": t, "layer": layer_of(t)})
    return units


UNIT_BY_NAME = {}
_THROWN = {}


def thrown(unit, name, arity=None, stack=()):
    """업무 예외: 메서드 안(같은 클래스 private 메서드 포함)에서 직접 만드는 것과, 주입받은 단위의 메서드를 불러 올라오는 것."""
    key = (unit["api"].name, name, arity)
    if key in _THROWN:
        return _THROWN[key]
    if key in stack:
        return set()
    impl = unit["impl"] or unit["api"]
    helpers = impl.private_bodies()
    fields = {param: typ.split("<")[0].split(".")[-1] for typ, param in impl.constructor_params}
    found = set()
    for m in impl.methods + [x for x in impl._members() if "private" in x["mods"]]:
        if m["name"] != name or (arity is not None and len(m["params"]) != arity):
            continue
        bodies = [m["body"]]
        seen = set()
        k = 0
        while k < len(bodies):
            for helper in re.findall(r"\b(\w+)\(", bodies[k]):
                if helper in helpers and helper not in seen:
                    seen.add(helper); bodies.append(helpers[helper])
            k += 1
        for body in bodies:
            found |= {e for e in re.findall(r"new (\w+Exception)\(", body) if e in BUSINESS_EXCEPTIONS}
            for field, called in re.findall(r"\b(\w+)\.(\w+)\(", body):
                target = UNIT_BY_NAME.get(fields.get(field))
                if target is not None and target is not unit:
                    found |= thrown(target, called, None, stack + (key,))
    _THROWN[key] = found
    return found


def method_rows(unit):
    api, impl = unit["api"], unit["impl"]
    impl_methods = {}
    helpers = impl.private_bodies() if impl is not None else {}
    if impl is not None:
        for m in impl.methods:
            impl_methods.setdefault((m["name"], len(m["params"])), m)
    rows = []
    for m in api.methods:
        im = impl_methods.get((m["name"], len(m["params"])), m)
        params = ", ".join(simple(t) for t, _ in m["params"])
        exc = sorted(thrown(unit, m["name"], len(m["params"])))
        rows.append({
            "sig": f"{m['name']}({params})", "returns": m["type"],
            "doc": m["doc"] or im["doc"] or "-", "tx": transaction_of(im, impl, unit["layer"], m["name"]),
            "exc": ", ".join(f"{e.replace('Exception', '')} {BUSINESS_EXCEPTIONS[e]}" for e in exc) or "-",
            "annotations": im["annotations"],
        })
    return rows


def mapping(annotations):
    m = re.search(r"@(Get|Post|Put|Patch|Delete|Request)Mapping(?:\((?:value\s*=\s*|path\s*=\s*)?\"?([^\")]*)\"?)?",
                  annotations)
    if not m:
        return None, None
    verb = {"Request": ""}.get(m.group(1), m.group(1).upper())
    return verb, (m.group(2) or "")


# ---------------------------------------------------------------- 문서 쓰기

def md_cell(text):
    return (text or "").replace("|", "\\|").replace("\n", " ")


def mermaid(area, units, all_units):
    names = {u["api"].name for u in units}
    ids = {}

    def node(name):
        if name not in ids:
            ids[name] = "n%d" % len(ids)
        return ids[name]

    lines = ["```mermaid", "flowchart LR"]
    for label in ["Controller", "flow", "Service", "BLO", "DAO", "작업자"]:
        members = sorted(u["api"].name for u in units if u["layer"] == label)
        if not members:
            continue
        lines.append(f'  subgraph {label.replace("작업자", "worker")}["{label}"]')
        for name in members:
            lines.append(f'    {node(name)}["{name}"]')
        lines.append("  end")
    known = {u["api"].name: u for u in all_units}
    outside = set()
    edges = set()
    for u in units:
        src = u["impl"] or u["api"]
        for typ, _ in src.constructor_params:
            dep = typ.split("<")[0].split(".")[-1]
            if dep in ("ObjectProvider", "Optional", "List") and "<" in typ:
                dep = re.sub(r".*<\s*|\s*>.*", "", typ).split(".")[-1]
            if dep == u["api"].name or dep not in known:
                continue
            if dep not in names:
                if known[dep]["layer"] not in ("BLO", "DAO", "Service"):
                    continue
                outside.add(dep)
            edges.add((u["api"].name, dep))
    if outside:
        lines.append('  subgraph other["다른 영역"]')
        for name in sorted(outside):
            lines.append(f'    {node(name)}["{name}"]')
        lines.append("  end")
    for a, b in sorted(edges):
        lines.append(f"  {node(a)} --> {node(b)}")
    lines.append("```")
    return "\n".join(lines)


def area_doc(area, units, models, all_units):
    out = [f"# {area} 영역 클래스 명세", "",
           "> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.", "",
           "## 흐름", "", "화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.", "",
           mermaid(area, units, all_units), ""]
    counts = {}
    for u in units:
        counts[u["layer"]] = counts.get(u["layer"], 0) + 1
    out += ["## 한눈에", "", "| 계층 | 수 |", "|---|---|"]
    out += [f"| {k} | {counts[k]} |" for k in sorted(counts, key=lambda k: LAYER_ORDER.get(k, 9))]
    out.append("")
    for label in ["Controller", "flow", "Service", "BLO", "DAO", "작업자"]:
        group = sorted((u for u in units if u["layer"] == label), key=lambda u: u["api"].name)
        if not group:
            continue
        out += [f"## {label}", ""]
        for u in group:
            out += unit_section(u)
    if models:
        out += ["## 모델(계층 사이를 오가는 데이터)", "", "| 이름 | 종류 | 설명 |", "|---|---|---|"]
        for t in sorted(models, key=lambda t: t.name):
            out.append(f"| {t.name} | {t.kind} | {md_cell(t.doc)} |")
        out.append("")
    return "\n".join(out).rstrip() + "\n"


def unit_section(u):
    api, impl, layer = u["api"], u["impl"], u["layer"]
    rel = os.path.relpath(api.path, ROOT).replace(os.sep, "/")
    title = api.name + (f" / {impl.name}" if impl is not None and impl is not api else "")
    out = [f"### {title}", "", f"- 계층: {layer}", f"- 원본: [`{rel}`](../../{rel})"]
    role = api.doc or (impl.doc if impl is not None else "")
    if role:
        out.append(f"- 역할: {role}")
    src = impl or api
    injected = [simple(t) for t, _ in src.constructor_params]
    if injected:
        out.append("- 주입받는 것: " + ", ".join(f"`{t}`" for t in injected))
    if layer == "DAO" and impl is not None:
        table = re.search(r'Table\.of\("([\w.]+)"', impl.text)
        base = impl.extends.split("<")[0] if impl.extends else "없음"
        out.append(f"- 소유 표: {table.group(1) if table else '없음(조회 전용)'}")
        out.append(f"- Base: {base}")
        out.append(f"- [고유 SQL]: {impl.text.count('[고유 SQL]')}곳")
    if layer == "Controller":
        _, base_path = mapping(api.annotations)
        out.append(f"- 기본 경로: `{base_path or '/'}`")
    out.append("")
    rows = method_rows(u)
    if not rows:
        return out
    if layer == "Controller":
        out += ["| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |", "|---|---|---|---|---|"]
        _, base_path = mapping(api.annotations)
        for m, r in zip(api.methods, rows):
            verb, path = mapping(r["annotations"])
            if verb is None:
                continue
            body = [simple(t) for t, n in m["params"] if "@RequestBody" in "".join([])]
            dto = request_body(api, m)
            out.append(f"| {verb} `{(base_path or '') + path}` | {m['name']} | {md_cell(dto)} | "
                       f"{md_cell(r['returns'])} | {md_cell(r['doc'])} |")
    elif layer == "Service":
        out += ["| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |", "|---|---|---|---|---|"]
        for r in rows:
            out.append(f"| `{md_cell(r['sig'])}` | {md_cell(r['returns'])} | {md_cell(r['doc'])} | "
                       f"{md_cell(r['tx'])} | {r['exc']} |")
    else:
        out += ["| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |", "|---|---|---|---|"]
        for r in rows:
            out.append(f"| `{md_cell(r['sig'])}` | {md_cell(r['returns'])} | {md_cell(r['doc'])} | {r['exc']} |")
    out.append("")
    return out


def request_body(api, method):
    m = re.search(r"\b" + method["name"] + r"\(((?:[^()]|\([^)]*\))*)\)", api.text[method["start"]:])
    if not m:
        return "-"
    bodies = re.findall(r"@RequestBody\s+(?:@\w+\s+)?([\w.<>]+)", m.group(1))
    return ", ".join(simple(b) for b in bodies) or "-"


def index_doc(areas):
    out = ["# Core 클래스 명세서", "",
           "영역(업무 패키지)마다 한 장이다. 각 장은 흐름 그림, 계층별 클래스(역할·주입받는 인터페이스·공개 메서드 표), "
           "모델 목록으로 되어 있다. 구조 규칙과 그 이유는 [Core 설계 문서](../core-architecture.md)에 있다.", "",
           "## 읽는 법", "",
           "- 한 항목은 인터페이스와 그 구현(`XxxImpl`)을 한 묶음으로 보인다. 구현이 따로 없는 빈(작업자·예약 작업)은 "
           "클래스 하나로 보인다.",
           "- 트랜잭션: Service 인터페이스 메서드는 AOP 기본 규칙(`규칙`: get·list·find·count로 시작하면 readOnly, 나머지는 "
           "쓰기, 모든 예외에 되돌림)을 받고, 규칙과 다른 것만 구현 메서드에 `@Transactional`로 적는다(`있음 (...)`). "
           "flow는 트랜잭션 없이 Service 단계와 모델 호출의 순서를 정한다. 나머지 계층은 트랜잭션을 열지 않는다"
           "(구조 시험 `transaction`, `TransactionBoundaryTest`).",
           "- 업무 예외: 그 메서드(같은 클래스 private 메서드 포함)가 직접 만드는 `framework/exception` 예외와, "
           "주입받은 BLO·DAO 메서드를 불러 올라오는 예외를 합친 것이다(이름과 HTTP 상태). 원본 글자를 읽어 모은 "
           "것이라 실제로 그 길을 타지 않는 예외가 들어 있을 수 있다.",
           "- DAO의 소유 표: 그 DAO가 `Table.of(...)`로 맡은 표다. 표 하나는 쓰기 DAO 하나만 맡는다.",
           "- [고유 SQL]: Base가 만드는 기본 SQL로 안 되는 곳(insert-select, update-from 등)에 붙인 표시의 수다.", "",
           "다시 만들기:", "", "```powershell", "python core/scripts/core_spec.py", "```", "",
           "## 영역", "", "| 영역 | 패키지 | Controller | flow | Service | BLO | DAO | 작업자 | 모델 |",
           "|---|---|---|---|---|---|---|---|---|"]
    for area, package, counts in areas:
        out.append(f"| [{area}]({area}.md) | `{package}` | " +
                   " | ".join(str(counts.get(k, 0)) for k in ["Controller", "flow", "Service", "BLO", "DAO", "작업자", "모델"]) + " |")
    return "\n".join(out) + "\n"


def collect():
    types = []
    for top in ("common", "core"):
        for dirpath, _, files in os.walk(os.path.join(SRC, top)):
            for f in sorted(files):
                if f.endswith(".java") and f != "package-info.java":
                    t = JavaType(os.path.join(dirpath, f))
                    if t.ok:
                        t.area = top + "-" + os.path.relpath(dirpath, os.path.join(SRC, top)).split(os.sep)[0]
                        types.append(t)
    return types


def generate():
    types = collect()
    all_units = build_units(types)
    UNIT_BY_NAME.update({u["api"].name: u for u in all_units})
    docs, areas = {}, []
    for area in sorted({t.area for t in types}):
        units = [u for u in all_units if u["api"].area == area]
        unit_paths = {u["api"].path for u in units} | {u["impl"].path for u in units if u["impl"] is not None}
        models = [t for t in types if t.area == area and t.path not in unit_paths and layer_of(t) == "모델"
                  and t.public]
        if not units and not models:
            continue
        docs[area + ".md"] = area_doc(area, units, models, all_units)
        counts = {}
        for u in units:
            counts[u["layer"]] = counts.get(u["layer"], 0) + 1
        counts["모델"] = len(models)
        top, name = area.split("-", 1)
        areas.append((area, f"com.ekl.{top}.{name}", counts))
    docs["README.md"] = index_doc(areas)
    return docs


def main():
    docs = generate()
    if "--check" in sys.argv:
        stale = [n for n, text in docs.items()
                 if not os.path.exists(os.path.join(OUT, n)) or open(os.path.join(OUT, n), encoding="utf-8").read() != text]
        extra = [n for n in os.listdir(OUT) if n.endswith(".md") and n not in docs] if os.path.isdir(OUT) else []
        if stale or extra:
            print("docs/core-spec가 원본과 다름:", ", ".join(stale + extra))
            return 1
        print("docs/core-spec 최신")
        return 0
    os.makedirs(OUT, exist_ok=True)
    for n in os.listdir(OUT):
        if n.endswith(".md") and n not in docs:
            os.remove(os.path.join(OUT, n))
    for n, text in docs.items():
        with open(os.path.join(OUT, n), "w", encoding="utf-8", newline="\n") as f:
            f.write(text)
    print(f"{len(docs)}개 파일을 {os.path.relpath(OUT, ROOT)}에 씀")
    return 0


if __name__ == "__main__":
    sys.exit(main())
