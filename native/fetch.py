"""Download the decoder guest from a successful Build run on main or from RUN_ID."""
import json, pathlib, subprocess, sys, tempfile

import guest

ROOT = guest.ROOT


def latest_main_run(run=subprocess.run):
    """The ID of the newest successful Build run that a push to main started."""
    # Only push runs: a pull request from a fork's own branch named main would match the branch alone.
    listed = run(["gh", "run", "list", "--workflow", "Build", "--branch", "main", "--event", "push",
                  "--status", "success", "--limit", "1", "--json", "databaseId"],
                 stdout=subprocess.PIPE, text=True)
    if listed.returncode != 0:
        raise SystemExit("gh could not list Build runs; its message is above.")
    runs = json.loads(listed.stdout)
    if not runs:
        raise SystemExit("There is no successful Build run on main to take a guest from; pass a run ID.")
    return str(runs[0]["databaseId"])


def fetch(run_id):
    if not run_id.isdigit():
        raise SystemExit(f"{run_id} is not a run ID.")
    target = ROOT / "native/out/guest"
    target.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as temp:
        staging = pathlib.Path(temp)
        subprocess.run(["gh", "run", "download", run_id, "-n", "guest", "-D", temp], check=True)
        record = json.loads((staging / "guest.json").read_text())
        guest.require_pin(staging / "decoder.wasm", record["decoder_wasm"]["sha256"])
        for name in ("native/build-wasm.sh", "native/wasm/decoder.c"):
            guest.require_pin(ROOT / name, record["recipe"][name])
        (target / "provenance.json").unlink(missing_ok=True)
        for name in ("guest.json", "decoder.wasm"):
            (staging / name).replace(target / name)
    print(f"Installed the decoder guest from Build run {run_id}")


if __name__ == "__main__":
    if len(sys.argv) > 2:
        sys.exit(__doc__)
    fetch(sys.argv[1] if len(sys.argv) == 2 else latest_main_run())
