<div align="center">
  <img src="docs/assets/aynox-hero.webp" alt="AYNOX-Library — digital knowledge and learning artwork" width="100%" />

  <h1>AYNOX-Library</h1>
  <p><strong>Your personal gateway to books, research, and knowledge.</strong></p>
  <p>A native Android library for discovering learning resources, organizing your reading, and studying with on-device tools.</p>

  <p>
    <a href="https://github.com/AymenXD257/AYNOX-Library"><img src="https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white" alt="Android" /></a>
    <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin" />
    <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
    <img src="https://img.shields.io/badge/Sources-414%20registered-6554C0" alt="414 registered sources" />
    <img src="https://img.shields.io/badge/Themes-21-344563" alt="21 themes" />
    <img src="https://img.shields.io/badge/Languages-English%20%7C%20Arabic%20%7C%20French-00897B" alt="English, Arabic and French" />
  </p>

  <p>
    <a href="#features">Features</a> ·
    <a href="#screenshots">Screenshots</a> ·
    <a href="#mathematics--bibmath">Bibm@th</a> ·
    <a href="#technology-stack">Technology</a> ·
    <a href="#build-from-source">Build</a>
  </p>
</div>

---

## Overview

**AYNOX-Library** is a native Android application built with **Kotlin**, **Jetpack Compose**, and **Material 3**. It brings together discovery from a broad catalog of educational and research sources with a personal reading library, multiple document readers, and lightweight on-device study assistance.

The project is designed around three ideas:

- **Discover:** search across books, open educational resources, university repositories, and specialist libraries.
- **Organize:** keep a personal library with favorites, collections, bookmarks, highlights, downloads, and reading progress.
- **Study:** read supported formats, work with mathematical content, translate text, and use a local AI assistant.

> The hero image above is illustrative project artwork. The screenshot below is captured from the actual application.

## Features

### Discovery and search

- **414 registered source entries** across mathematics, statistics, programming, science, engineering, academic research, open textbooks, and multilingual libraries.
- Source management with source-level availability classifications.
- Smart search routing that selects a focused set of relevant providers, with an option to search all libraries.
- Search ranking designed around title, author, subject, language, and educational relevance.
- Cover-aware book discovery and source-specific metadata handling.
- Bounded provider concurrency, request timeouts, and cancellation of stale searches.

### Personal library

- Favorites and custom collections.
- Bookmarks and reading highlights.
- Reading history and progress tracking.
- Download management with format-aware handling.
- Local persistence using Room and DataStore.

### Reading experience

- Dedicated support paths for **PDF, EPUB, HTML, and TXT** content.
- EPUB and HTML content extraction for readable in-app study material.
- Mathematical formula and notation rendering for supported HTML/EPUB content.
- Reader controls and reading-position support.
- Graceful external-page fallback when a source cannot be rendered reliably in-app.

> Download availability depends on the individual provider and the formats it actually exposes. Search-only and preview-only records are not presented as downloadable files.

### On-device study tools

- Local Qwen-based assistant powered by **LiteRT-LM**; the model runs on the device after it has been obtained by the user.
- On-device translation through **Google ML Kit**, subject to the availability of the required language models.
- No Gemini, OpenRouter, or cloud-hosted LLM is required by the local AI pipeline.

### Personalization and accessibility

- **21 themes**, including Graphite and AMOLED Black.
- English, Arabic, and French interface support.
- Right-to-left layout support for Arabic.
- Material 3-based interface and adaptive Compose layouts.

## Screenshots

<div align="center">
  <img src="docs/assets/discover-screen.webp" alt="AYNOX-Library Discover screen showing searchable library categories and source counts" width="340" />
  <p><em>Discover — browse subject areas and manage the registered libraries.</em></p>
</div>

More screenshots can be added to `docs/assets/` as new screens are captured from the running app. Only genuine app captures should be placed in this gallery.

## Mathematics & Bibm@th

AYNOX-Library includes a dedicated **Bibm@th** catalog integration for publicly accessible mathematics learning material.

The bundled catalog snapshot reported by the project contains:

| Catalog item | Count |
|---|---:|
| Unique indexed entries | **3,513** |
| Public sections represented | **19** |
| PDF entries | **496** |
| HTML pages | **2,791** |
| Interactive automatismes previews | **226** |

The integration is designed to preserve the original French content, canonical page links, educational structure, and mathematical notation. It supports searching and in-app reading for supported HTML content, with an external-page fallback when needed.

The catalog intentionally distinguishes downloadable files from HTML pages and interactive previews. It does **not** invent PDF downloads for online-only exercises.

Additional mathematics sources reported in the source catalog include resources such as **OEIS**, **NIST Digital Library of Mathematical Functions**, **The Stacks Project**, **Open Logic Project**, and university mathematics notes and textbooks.

> Catalog totals describe the bundled index snapshot and may change as upstream websites update their content or availability.

## Source availability

The latest project source-status report recorded the following distribution across the 414 registered source entries:

| Status | Entries | Meaning |
|---|---:|---|
| Fully functional | **288** | Search and at least one supported content/download path are available. |
| Search only | **123** | Search results are available, but an in-app downloadable file path is not verified. |
| Restricted | **1** | Access is limited by the source. |
| Unavailable | **2** | The source was not usable during the status audit. |

These are project audit figures, not a guarantee that every upstream service is continuously online. Provider availability can change independently of the app.

## Technology stack

| Area | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose, Material 3 |
| Architecture | ViewModels, repositories, provider interfaces, dependency injection via app container |
| Local database | Room |
| Preferences | DataStore |
| Navigation | Navigation Compose |
| Networking | OkHttp and provider-specific parsers |
| Image loading | Coil |
| Local AI | Qwen model with LiteRT-LM |
| Translation | Google ML Kit Translation |
| Testing | JUnit and Robolectric |

## Architecture at a glance

```text
Compose UI
  ├── Home / Discover / Library / Reader / Settings
  └── ViewModels
        │
        ▼
Repositories and app container
  ├── Book search and ranking
  ├── Download and reading state
  └── Local library persistence
        │
        ├── Provider registry ──> 414 registered source entries
        ├── Room / DataStore
        ├── Reader engines ─────> PDF / EPUB / HTML / TXT
        └── On-device tools ────> Local Qwen / ML Kit
```

The application is designed not to perform provider discovery requests at startup. Network activity is initiated by user-facing discovery/search or other network-dependent actions.

## Build from source

### Requirements

- Android Studio with the Android SDK components required by the project.
- A compatible JDK for the Gradle wrapper.
- Git.

### Clone

```bash
git clone https://github.com/AymenXD257/AYNOX-Library.git
cd AYNOX-Library
```

### Build the debug APK

On Linux or macOS:

```bash
chmod +x gradlew
./gradlew :app:assembleDebug
```

On Windows PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Local configuration

Some optional Firebase-related project components may require a configuration file from your own Firebase project. Keep local configuration, signing keys, service credentials, and private tokens out of source control. Do not copy another developer's signing key into your build.

## Project principles

- Native Android implementation; not a Flutter wrapper.
- Local-first reading, library data, and AI assistance.
- No cloud LLM dependency in the local AI assistant.
- No fabricated download links or unsupported format claims.
- Respect upstream source access restrictions and content availability.
- Preserve source attribution by retaining links to the original providers.

## Contributing

Issues and focused pull requests are welcome. Before proposing a provider integration, please verify that the source is publicly reachable, identify its real search and content endpoints, and document whether it supports search, preview, reading, and downloading.

For bug reports, include:

- Android version and device model.
- App screen and steps to reproduce.
- Relevant sanitized log output.
- Provider name and content URL, when the issue concerns a source.

Never include API tokens, signing keys, private credentials, or personal library data in an issue.

## Credits and content ownership

AYNOX-Library indexes and links to independent third-party libraries and repositories. Their books, articles, metadata, logos, and websites remain the property of their respective owners and are governed by their own licenses and access terms. Please consult the original provider before reusing any third-party content.

## License

A repository license has not been specified in this README package. Until a license is added by the maintainer, do not assume that the source code is available for unrestricted reuse.

---

<div align="center">
  <strong>AYNOX-Library</strong><br />
  <sub>Discover more. Read smarter. Keep learning.</sub><br />
  <a href="https://github.com/AymenXD257/AYNOX-Library">GitHub Repository</a>
</div>
