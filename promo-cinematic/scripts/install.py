import json
import shutil
import subprocess
import sys
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


def main():
    npm = shutil.which("npm.cmd")
    if not npm:
        raise RuntimeError("npm.cmd is unavailable")
    subprocess.run([npm, "install", "--ignore-scripts", "--no-audit", "--no-fund"], cwd=ROOT, timeout=180, check=True)
    subprocess.run([sys.executable, "-X", "utf8", "scripts/prepare.py"], cwd=ROOT, timeout=30, check=True)
    print(json.dumps({"setup": "ok"}))


if __name__ == "__main__":
    main()
