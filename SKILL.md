---
name: integer-video-vault-android-public-copy
description: Use when you need to work on the Android media vault that stores imported media through reversible positive-integer representations.
---

# IntegerVideoVault Android

This skill documents the Android media-vault source project and its reversible integer storage pipeline.

## Scope

- Preserve the exact-byte, original-length, and SHA-256 integrity contract described in the README.
- Work carefully across content-provider import, chunked integer storage, reconstruction, verification, and Media3 playback.
- Review Gradle and Android configuration before changing build or device behavior.

## Limitations

Installing this skill does not build or install the Android application and does not establish that an emulator or device is available.
