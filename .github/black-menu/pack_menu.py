"""Add the public pack's actual FancyMenu layout to the disposable client."""
import hashlib
import shutil
import zipfile
from pathlib import Path


MODS = {
    8752297: ("fancymenu_neoforge_3.9.12_MC_1.21.1.jar", "fd0f446c22bb42a0a3ac5cbdcb614abcba5a70f99e2a0cda6556a8efad2859a5"),
    5453382: ("melody_neoforge_1.0.10_MC_1.21.jar", "6b973a4564703c531fc0eae09db08b07a38091e0a743c687b8d2049457e84871"),
    5453385: ("konkrete_neoforge_1.9.9_MC_1.21.jar", "791c5538751dd3015ef3a2ce92d98719e1a28a48ebbd817b78506771256654cd"),
    8552907: ("drippyloadingscreen_neoforge_3.1.5_MC_1.21.1.jar", "f1fcb6cf3cbc7a6055fed0912bf284a7c455a0830de42460943fc5e130072759"),
}


def prepare(download, dist, game, libs, receipts):
    for file_id, (name, digest) in MODS.items():
        url = f"https://mediafilez.forgecdn.net/files/{file_id//1000}/{file_id%1000}/{name}"
        assert hashlib.sha256(download(url, libs/name)).hexdigest() == digest
    archive = dist / "public-pack.zip"
    download("https://mediafilez.forgecdn.net/files/9606/6/Cobblemon-Unyielding-1.0.14.zip", archive)
    with archive.open("rb") as stream:
        assert hashlib.file_digest(stream, "sha1").hexdigest() == "35fa5b5915c22fe59c0cef86dec0f7602430b4d4"
    with zipfile.ZipFile(archive) as pack:
        for entry in pack.infolist():
            if entry.is_dir() or not entry.filename.startswith(("overrides/config/fancymenu/", "overrides/config/drippyloadingscreen/")):
                continue
            rel = Path(entry.filename.removeprefix("overrides/"))
            assert not rel.is_absolute() and ".." not in rel.parts
            target = game / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            with pack.open(entry) as source, target.open("wb") as out:
                shutil.copyfileobj(source, out)
    layout = game / "config/fancymenu/customization/menu.txt"
    assert hashlib.sha256(layout.read_bytes()).hexdigest() == "2bf78e79bcdd4b1003761abba5cb8556f5c455cdca6d1239f18b27f1106bcf79"
    (receipts / "pack-menu.txt").write_text("Public pack 1.0.14, file 9606006. Exact shipped title layout.\n")
