"""Select one exact distributable without changing the public runtime dependencies."""
import os
import shutil
import sys
from pathlib import Path
from prepare import BASE_SHA, CANDIDATE_SHA, DIST, HARNESS, digest

if os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
    raise SystemExit("Hosted fixture only")
phase = sys.argv[1]
if phase not in ("baseline", "candidate"):
    raise SystemExit("Unknown phase")
source = DIST / ("base" if phase == "baseline" else "candidate") / "Unyielding-1.2.3.jar"
assert digest(source) == (BASE_SHA if phase == "baseline" else CANDIDATE_SHA)
shutil.copy2(source, HARNESS / "libs/Unyielding-1.2.3.jar")
