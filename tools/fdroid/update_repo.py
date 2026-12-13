#!/usr/bin/env python3
"""Regenerate the F-Droid repo index for Shade Launcher 2.

Run from inside the F-Droid working directory (the one containing
config.yml, keystore.p12, metadata/ and repo/<apk file(s)>). See the CI
workflow (.github/workflows/shade-ci.yml, job "publish-fdroid") for how
this is wired up, or docs/fdroid-repo.md for the manual/local version.
"""
import sys
import os

sys.path.insert(0, os.path.join(os.path.dirname(__file__)))
import icon_patch  # noqa: E402

icon_patch.install()

import fdroidserver.update as update  # noqa: E402

sys.argv = ["fdroid update", "-v"]
update.main()
