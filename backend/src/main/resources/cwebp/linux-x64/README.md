# cwebp

Converts photos to WebP on the server (ADR 0017). Used on Linux x64 only; elsewhere the `cwebp` of the system is used.

- Version: libwebp 1.6.0
- Origin: https://storage.googleapis.com/downloads.webmproject.org/releases/webp/libwebp-1.6.0-linux-x86-64.tar.gz
- SHA-256 of the archive: `1c5ffab71efecefa0e3c23516c3a3a1dccb45cc310ae1095c6f14ae268e38067`
- SHA-256 of `cwebp`: `5ac7ece6bdda1587f3c169ce74ab2734994f9d14e07fc5358208443c1b29edec`

Dependabot does not follow it: compare the version with https://developers.google.com/speed/webp/download at each release, then
replace the file, this page and the digest in `CwebpProgramTests`.
