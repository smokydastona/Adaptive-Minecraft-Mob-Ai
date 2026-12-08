#!/usr/bin/env python3
"""Search public project/package APIs and emit links for broader manual research."""

from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import asdict, dataclass
import json
import os
from pathlib import Path
import sys
from typing import Any, Callable
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlencode, urlsplit
from urllib.request import Request, urlopen


USER_AGENT = "adaptive-mob-ai-source-research/1.0"
TIMEOUT_SECONDS = 12


@dataclass(frozen=True)
class SearchResult:
    source: str
    title: str
    url: str
    description: str = ""


def _request_json(url: str, headers: dict[str, str] | None = None) -> Any:
    request_headers = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    request_headers.update(headers or {})
    request = Request(url, headers=request_headers)
    with urlopen(request, timeout=TIMEOUT_SECONDS) as response:
        return json.loads(response.read().decode("utf-8"))


def _text(value: Any) -> str:
    return value.strip() if isinstance(value, str) else ""


def search_github(query: str, limit: int) -> list[SearchResult]:
    url = "https://api.github.com/search/repositories?" + urlencode(
        {"q": query, "per_page": limit, "sort": "stars"}
    )
    headers = {}
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = _request_json(url, headers)
    return [
        SearchResult(
            "GitHub",
            _text(item.get("full_name")),
            _text(item.get("html_url")),
            _text(item.get("description")),
        )
        for item in data.get("items", [])
        if isinstance(item, dict) and _text(item.get("html_url"))
    ]


def search_gitlab(query: str, limit: int) -> list[SearchResult]:
    url = "https://gitlab.com/api/v4/projects?" + urlencode(
        {"search": query, "simple": "true", "per_page": limit, "order_by": "star_count"}
    )
    data = _request_json(url)
    return [
        SearchResult(
            "GitLab",
            _text(item.get("path_with_namespace")),
            _text(item.get("web_url")),
            _text(item.get("description")),
        )
        for item in data
        if isinstance(item, dict) and _text(item.get("web_url"))
    ]


def search_codeberg(query: str, limit: int) -> list[SearchResult]:
    url = "https://codeberg.org/api/v1/repos/search?" + urlencode(
        {"q": query, "limit": limit}
    )
    data = _request_json(url)
    return [
        SearchResult(
            "Codeberg",
            _text(item.get("full_name")),
            _text(item.get("html_url")),
            _text(item.get("description")),
        )
        for item in data.get("data", [])
        if isinstance(item, dict) and _text(item.get("html_url"))
    ]


def search_npm(query: str, limit: int) -> list[SearchResult]:
    url = "https://registry.npmjs.org/-/v1/search?" + urlencode(
        {"text": query, "size": limit}
    )
    data = _request_json(url)
    results = []
    for item in data.get("objects", []):
        if not isinstance(item, dict):
            continue
        package = item.get("package")
        if not isinstance(package, dict):
            continue
        name = _text(package.get("name"))
        if name:
            results.append(
                SearchResult(
                    "npm",
                    name,
                    f"https://www.npmjs.com/package/{quote(name, safe='@/')}",
                    _text(package.get("description")),
                )
            )
    return results


def search_crates(query: str, limit: int) -> list[SearchResult]:
    url = "https://crates.io/api/v1/crates?" + urlencode(
        {"q": query, "per_page": limit}
    )
    data = _request_json(url)
    return [
        SearchResult(
            "crates.io",
            _text(item.get("name")),
            f"https://crates.io/crates/{quote(_text(item.get('id')))}",
            _text(item.get("description")),
        )
        for item in data.get("crates", [])
        if isinstance(item, dict) and _text(item.get("id"))
    ]


def search_modrinth(query: str, limit: int) -> list[SearchResult]:
    url = "https://api.modrinth.com/v2/search?" + urlencode(
        {"query": query, "limit": limit}
    )
    data = _request_json(url)
    return [
        SearchResult(
            "Modrinth",
            _text(item.get("title")) or _text(item.get("slug")),
            _text(item.get("project_url"))
            or f"https://modrinth.com/project/{quote(_text(item.get('slug')))}",
            _text(item.get("description")),
        )
        for item in data.get("hits", [])
        if isinstance(item, dict) and _text(item.get("slug"))
    ]


def search_maven_central(query: str, limit: int) -> list[SearchResult]:
    url = "https://search.maven.org/solrsearch/select?" + urlencode(
        {"q": query, "rows": limit, "wt": "json"}
    )
    data = _request_json(url)
    return [
        SearchResult(
            "Maven Central",
            f"{_text(item.get('g'))}:{_text(item.get('a'))}",
            "https://search.maven.org/artifact/"
            + "/".join(quote(_text(item.get(key)), safe="") for key in ("g", "a", "latestVersion")),
            f"Latest version: {_text(item.get('latestVersion'))}",
        )
        for item in data.get("response", {}).get("docs", [])
        if isinstance(item, dict) and _text(item.get("g")) and _text(item.get("a"))
    ]


PROVIDERS: dict[str, Callable[[str, int], list[SearchResult]]] = {
    "github": search_github,
    "gitlab": search_gitlab,
    "codeberg": search_codeberg,
    "npm": search_npm,
    "crates": search_crates,
    "modrinth": search_modrinth,
    "maven": search_maven_central,
}


def build_search_links(query: str) -> dict[str, str]:
    encoded = quote(query, safe="")
    return {
        "GitHub code": f"https://github.com/search?q={encoded}&type=code",
        "Sourcegraph": f"https://sourcegraph.com/search?q=context%3Aglobal%20{encoded}",
        "grep.app": f"https://grep.app/search?q={encoded}",
        "Gitee": f"https://gitee.com/search?utf8=%E2%9C%93&q={encoded}&type=repository",
        "PyPI": f"https://pypi.org/search/?q={encoded}",
        "NuGet": f"https://www.nuget.org/packages?q={encoded}",
        "Go packages": f"https://pkg.go.dev/search?q={encoded}",
        "RubyGems": f"https://rubygems.org/search?query={encoded}",
        "Packagist": f"https://packagist.org/?query={encoded}",
        "Papers With Code": f"https://paperswithcode.com/search?q={encoded}",
        "Hugging Face": f"https://huggingface.co/models?search={encoded}",
        "CurseForge Minecraft": (
            "https://www.curseforge.com/minecraft/search?"
            + urlencode({"class": "mc-mods", "search": query})
        ),
        "Awesome Lists": f"https://github.com/topics/awesome-list?q={encoded}",
        "Stack Overflow": f"https://stackoverflow.com/search?q={encoded}",
    }


def search_sources(
    query: str,
    limit: int,
    sources: list[str] | None = None,
) -> tuple[list[SearchResult], dict[str, str]]:
    selected = sources or list(PROVIDERS)
    results: list[SearchResult] = []
    errors: dict[str, str] = {}
    with ThreadPoolExecutor(max_workers=min(len(selected), 8)) as executor:
        futures = {
            executor.submit(PROVIDERS[name], query, limit): name for name in selected
        }
        for future in as_completed(futures):
            name = futures[future]
            try:
                results.extend(future.result())
            except (
                HTTPError,
                URLError,
                TimeoutError,
                OSError,
                ValueError,
                KeyError,
                TypeError,
                AttributeError,
            ) as error:
                errors[name] = f"{type(error).__name__}: {error}"
    return sorted(results, key=lambda result: (result.source.lower(), result.title.lower())), errors


def _markdown_escape(value: str) -> str:
    return (
        value.replace("\\", "\\\\")
        .replace("\n", " ")
        .replace("\r", " ")
        .replace("|", "\\|")
        .replace("[", "\\[")
        .replace("]", "\\]")
        .replace("`", "\\`")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .strip()
    )


def _markdown_url(value: str) -> str:
    parsed = urlsplit(value)
    if parsed.scheme != "https" or not parsed.netloc:
        return ""
    return (
        value.replace("\\", "%5C")
        .replace("(", "%28")
        .replace(")", "%29")
        .replace(" ", "%20")
        .replace("<", "%3C")
        .replace(">", "%3E")
    )


def render_markdown(
    query: str,
    results: list[SearchResult],
    errors: dict[str, str],
    links: dict[str, str],
) -> str:
    lines = [f"# Research results: {_markdown_escape(query)}", "", "## API results", ""]
    if results:
        lines.extend(
            (
                f"- [{_markdown_escape(result.title)}]({safe_url}) — "
                f"{_markdown_escape(result.source)}"
                if (safe_url := _markdown_url(result.url))
                else f"- {_markdown_escape(result.title)} — {_markdown_escape(result.source)}"
            )
            + (f": {_markdown_escape(result.description)}" if result.description else "")
            for result in results
        )
    else:
        lines.append("No results returned.")

    if errors:
        lines.extend(["", "## Sources that could not be queried", ""])
        lines.extend(f"- **{name}**: {_markdown_escape(message)}" for name, message in sorted(errors.items()))

    lines.extend(["", "## Search manually", ""])
    lines.extend(
        f"- [{_markdown_escape(name)}]({safe_url})"
        for name, url in links.items()
        if (safe_url := _markdown_url(url))
    )
    return "\n".join(lines) + "\n"


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("query", help="feature, API, package, or implementation to find")
    parser.add_argument("--limit", type=int, default=5, help="maximum results per API (1-25)")
    parser.add_argument(
        "--source",
        action="append",
        choices=sorted(PROVIDERS),
        dest="sources",
        help="API provider to query (repeatable; defaults to all providers)",
    )
    parser.add_argument("--format", choices=("markdown", "json"), default="markdown")
    parser.add_argument("--output", type=Path, help="write the report to this file instead of stdout")
    args = parser.parse_args(argv)
    if not args.query.strip():
        parser.error("query must not be empty")
    if not 1 <= args.limit <= 25:
        parser.error("--limit must be between 1 and 25")
    return args


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    query = args.query.strip()
    results, errors = search_sources(query, args.limit, args.sources)
    links = build_search_links(query)
    if args.format == "json":
        report = json.dumps(
            {
                "query": query,
                "results": [asdict(result) for result in results],
                "errors": errors,
                "search_links": links,
            },
            indent=2,
            ensure_ascii=False,
        ) + "\n"
    else:
        report = render_markdown(query, results, errors, links)

    try:
        if args.output:
            args.output.write_text(report, encoding="utf-8")
        else:
            sys.stdout.write(report)
    except OSError as error:
        print(f"Could not write research report: {error}", file=sys.stderr)
        return 2
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
