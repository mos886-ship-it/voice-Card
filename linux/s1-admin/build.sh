#!/usr/bin/env bash
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
target=${1:?Usage: bash build.sh /path/to/Dylan-S1-Admin.pyz}
/usr/bin/python3 - "$src" "$target" <<'PY'
from pathlib import Path
import sys
import zipfile

source, target = map(Path, sys.argv[1:])
with target.open("wb") as executable:
    executable.write(b"#!/usr/bin/python3\n")
    with zipfile.ZipFile(executable, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        archive.write(source / "s1_admin_app.py", "__main__.py")
        for name in ("host_status.py", "local_directory.py", "admin.css"):
            archive.write(source / name, name)
target.chmod(0o755)
PY
