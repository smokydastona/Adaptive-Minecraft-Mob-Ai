# Research Sources and Workflow

Use this guide to find implementation examples, libraries, APIs, algorithms, and project ideas beyond GitHub. Choose sources based on the question: upstream project code and official documentation are usually best for behavior and compatibility; registries and catalogs are useful for discovery; papers and community discussions provide context, not a substitute for validating an implementation.

## Source ecosystem

### Git hosting and project archives

- [GitHub](https://github.com/)
- [GitLab](https://gitlab.com/)
- [Bitbucket](https://bitbucket.org/)
- [Azure DevOps Repos](https://azure.microsoft.com/products/devops/repos)
- [SourceHut](https://sr.ht/)
- [Codeberg](https://codeberg.org/), plus [Forgejo](https://forgejo.org/) and [Gitea](https://about.gitea.com/) instances
- [Gitee](https://gitee.com/), [NotABug](https://notabug.org/), [Launchpad](https://launchpad.net/), and [Savannah](https://savannah.gnu.org/)
- [SourceForge](https://sourceforge.net/) and the [Apache Attic](https://attic.apache.org/) for archived or retired projects

### Project directories and curated lists

- [AlternativeTo](https://alternativeto.net/), [Open Source Alternative](https://opensourcealternative.to/), and [Open Hub](https://openhub.net/)
- [Open Source Observatory (OSOR)](https://interoperable-europe.ec.europa.eu/collection/open-source-observatory-osor)
- [Awesome Lists](https://github.com/topics/awesome-list) and focused community-maintained directories
- Search SourceForge and project-specific directories for software that is not mirrored on major forges

Directories are discovery tools. Follow their links to the project's canonical repository and documentation before relying on details.

### Package registries

Packages may point to a repository hosted elsewhere, and their published source can differ from the current default branch. Check package metadata, release date, supported versions, license, and upstream links.

| Ecosystem | Registry |
|---|---|
| JavaScript | [npm](https://www.npmjs.com/), [Yarn package search](https://yarnpkg.com/) |
| Python | [PyPI](https://pypi.org/) |
| Java/JVM | [Maven Central](https://central.sonatype.com/) |
| .NET | [NuGet](https://www.nuget.org/) |
| Rust | [crates.io](https://crates.io/) |
| Go | [pkg.go.dev](https://pkg.go.dev/) |
| PHP | [Packagist](https://packagist.org/) |
| Ruby | [RubyGems](https://rubygems.org/) |
| C/C++ | [vcpkg](https://github.com/microsoft/vcpkg), [Conan Center](https://conan.io/center) |

### Code search

- [GitHub Code Search](https://github.com/search), [GitLab search](https://gitlab.com/search), and [Sourcegraph](https://sourcegraph.com/search)
- [grep.app](https://grep.app/) and [Searchcode](https://searchcode.com/)
- Search exact identifiers, method names, error messages, file names, and API versions in addition to feature descriptions. Code-search results can be incomplete or stale; open the surrounding code and verify its context.
- [PublicWWW](https://publicwww.com/) focuses on source code published on websites, not general repository search.

### Research and datasets

- [Papers With Code](https://paperswithcode.com/), [arXiv](https://arxiv.org/), and [OpenReview](https://openreview.net/) for papers and algorithm references
- [Hugging Face](https://huggingface.co/) for models, datasets, and demos
- [Kaggle](https://www.kaggle.com/) for datasets and notebooks
- [Zenodo](https://zenodo.org/) for research artifacts and versioned releases

Treat benchmarks and notebooks as claims to reproduce, not automatically comparable results. Check the paper, dataset, license, evaluation setup, and implementation version.

### Minecraft and game development

- [Modrinth](https://modrinth.com/), [CurseForge](https://www.curseforge.com/minecraft), [SpigotMC](https://www.spigotmc.org/), and [PaperMC](https://papermc.io/)
- [Fabric](https://fabricmc.net/), [NeoForge](https://neoforged.net/), and [Minecraft Forge](https://minecraftforge.net/) documentation and source
- [Godot Asset Library](https://godotengine.org/asset-library/asset), [Unity Asset Store](https://assetstore.unity.com/), and [Unreal Engine Marketplace](https://www.unrealengine.com/marketplace/) for ideas and assets; check each item's license and source availability
- Prefer official platform documentation and version-matched source when checking lifecycle events, mixins, registries, mappings, or mod APIs. A mod listing alone does not establish API compatibility or source availability.

### Developer communities and API examples

- [Stack Overflow](https://stackoverflow.com/), [DEV Community](https://dev.to/), [Hashnode](https://hashnode.com/), [Hacker News](https://news.ycombinator.com/), [Lobsters](https://lobste.rs/), and relevant Reddit communities
- [RapidAPI](https://rapidapi.com/), [Public APIs](https://publicapis.dev/), [Postman API Network](https://www.postman.com/explore), [APILayer](https://apilayer.com/), [Microsoft Graph samples](https://learn.microsoft.com/graph/sdks/sdks-overview), and [Google developer samples](https://developers.google.com/)
- Community answers and API collections are leads. Verify current endpoint behavior, authentication, rate limits, terms, and official SDK documentation before integrating.

### Historical sources

- [Internet Archive](https://archive.org/) for snapshots and historical project pages
- [Google Code Archive](https://code.google.com/archive/) for projects formerly hosted on Google Code
- SourceForge project archives and the Apache Attic for discontinued software

Archived code can help explain design history, but often has obsolete dependencies, APIs, or security assumptions. Avoid using it as a drop-in dependency without review.

## Scalable research workflow

1. **Define the question.** Record the target behavior, platform/version constraints, language, and what evidence would answer it.
2. **Search broadly.** Start with the canonical project/platform docs, then search multiple forges, code-search engines, relevant registries, curated directories, and domain-specific catalogs. For algorithmic questions, add papers and reproducible implementations.
3. **Use focused queries.** Combine feature terms with the actual stack and version. Examples: `Forge 1.20.1 mob goal injection`, `Minecraft entity navigation pathfinding`, `voxel terrain generation Java`, `reinforcement learning replay buffer`, or `Minecraft inventory screen API`.
4. **Follow provenance.** Go from a directory, package, search result, or discussion to the original project, release, documentation, and source revision. Prefer maintained, version-matched sources.
5. **Compare implementations.** Check at least two independent examples where practical. Note trade-offs, assumptions, dependencies, maintenance status, license, and whether the code is complete or illustrative.
6. **Validate locally.** Adapt the smallest relevant idea and verify it against this project's target versions, architecture, and tests. Do not copy code or add dependencies solely because a search result looks relevant.
7. **Keep a compact research record.** For useful findings, record the question, source URL, project/revision or access date, relevant API or file, license, key takeaway, and validation status. Link the record from the relevant issue, pull request, or documentation rather than collecting untraceable snippets.

For this project, prioritize Minecraft 1.20.1 and Forge 47.4.0-compatible sources, Java 17, and the project's existing server-side and optional-dependency boundaries. Confirm current compatibility in upstream documentation and source before relying on older tutorials or mod examples.

## Multi-source discovery CLI

`tools/research_sources.py` queries public search APIs for GitHub repositories, GitLab projects, Codeberg repositories, npm packages, Rust crates, Modrinth projects, and Maven Central artifacts. It also emits direct search links for sources without a suitable public search API, including Sourcegraph, grep.app, PyPI, NuGet, Go packages, Papers With Code, CurseForge, and Stack Overflow.

The script uses Python's standard library and does not upload project files; only the search phrase is sent to the selected public services. GitHub's unauthenticated API has low rate limits. Set `GITHUB_TOKEN` in the environment to use an existing token without placing it in the command line or report. A failed provider is listed in the report, and the command exits nonzero while preserving results from successful providers.

```bash
python tools/research_sources.py "Forge 1.20.1 mob pathfinding"
python tools/research_sources.py "procedural quest generation" --format json --output research.json
python tools/research_sources.py "voxel terrain" --source modrinth --source github --limit 10
python -m unittest discover -s tests -p "test_*.py"
```

The API adapters are a discovery aid, not exhaustive indexes. Follow results to their canonical project and verify revisions, compatibility, license, and source quality before using them.

## Reuse and source-quality checks

- Respect licenses and attribution requirements. A public repository, package, forum post, or asset is not automatically reusable under this project's license.
- Prefer official documentation, tagged releases, and maintained source over snippets without provenance.
- Check the date, supported platform versions, issue activity, release history, and whether examples compile in their stated context.
- Treat user-generated content and package metadata as untrusted input. Review code and dependency behavior before adoption.
- Keep secrets, private data, and credentials out of research notes, logs, and issue reports.
