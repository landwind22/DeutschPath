# Upstream Vendored Source

- Repository: https://github.com/dkaraush/tinyasr
- Pinned commit: `c2e03f26442ab2e4b9e14c3919a85eede2f86d84`
- License: Apache-2.0 (see `LICENSE`)
- Included paths: `Cargo.toml`, `LICENSE`, `README.md`, `src/`, `include/`
- Status: Unmodified upstream source (pure Rust, zero crates.io dependencies)
- Why vendored: The upstream git repository is ~2 GB due to committed model and benchmark files; vendoring only the ~755 KB Rust source keeps local builds and GitHub Actions CI fast and offline-reproducible.
