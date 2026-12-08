import unittest
from unittest.mock import patch

from tools import research_sources


class ResearchSourceTests(unittest.TestCase):
    def test_build_search_links_encodes_query(self):
        links = research_sources.build_search_links("voxel terrain")

        self.assertIn("voxel%20terrain", links["GitHub code"])
        self.assertIn("voxel+terrain", links["CurseForge Minecraft"])
        self.assertEqual(len(links), 14)

    def test_search_npm_maps_package_metadata(self):
        with patch.object(
            research_sources,
            "_request_json",
            return_value={
                "objects": [
                    {
                        "package": {
                            "name": "@sample/pathfinder",
                            "description": "Path finding helpers",
                        }
                    }
                ]
            },
        ):
            results = research_sources.search_npm("pathfinding", 5)

        self.assertEqual(len(results), 1)
        self.assertEqual(results[0].source, "npm")
        self.assertEqual(results[0].title, "@sample/pathfinder")
        self.assertEqual(
            results[0].url, "https://www.npmjs.com/package/@sample/pathfinder"
        )

    def test_search_sources_keeps_successes_and_reports_provider_errors(self):
        with (
            patch.dict(
                research_sources.PROVIDERS,
                {
                    "github": lambda query, limit: [
                        research_sources.SearchResult(
                            "GitHub", "owner/project", "https://github.com/owner/project"
                        )
                    ],
                    "gitlab": lambda query, limit: (_ for _ in ()).throw(
                        OSError("service unavailable")
                    ),
                },
                clear=True,
            )
        ):
            results, errors = research_sources.search_sources(
                "mob AI", 5, ["github", "gitlab"]
            )

        self.assertEqual([result.title for result in results], ["owner/project"])
        self.assertIn("gitlab", errors)
        self.assertIn("service unavailable", errors["gitlab"])

    def test_markdown_report_includes_failures_and_manual_sources(self):
        report = research_sources.render_markdown(
            "inventory | crafting",
            [research_sources.SearchResult("GitHub", "sample", "https://example.test")],
            {"npm": "HTTPError: rate limit"},
            {"Sourcegraph": "https://sourcegraph.com/"},
        )

        self.assertIn("inventory \\| crafting", report)
        self.assertIn("sample", report)
        self.assertIn("rate limit", report)
        self.assertIn("[Sourcegraph](https://sourcegraph.com/)", report)

    def test_markdown_report_escapes_untrusted_result_text_and_rejects_non_https_links(self):
        report = research_sources.render_markdown(
            "pathfinding\n# heading",
            [
                research_sources.SearchResult(
                    "GitHub", "[click](x)", "javascript:alert(1)", "description | details"
                )
            ],
            {},
            {},
        )

        self.assertIn("\\[click\\](x)", report)
        self.assertIn("# Research results: pathfinding # heading", report)
        self.assertNotIn("\n# heading", report)
        self.assertNotIn("javascript:", report)
        self.assertIn("description \\| details", report)


if __name__ == "__main__":
    unittest.main()
