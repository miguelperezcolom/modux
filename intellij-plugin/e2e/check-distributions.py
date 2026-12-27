"""Check the descriptors actually shipped in both IntelliJ ZIPs for this release."""
from io import BytesIO
from pathlib import Path
import sys
from zipfile import ZipFile


def descriptor(version):
    name = f"modux-intellij-plugin-{version}"
    with ZipFile(Path("build/distributions") / f"{name}.zip") as archive:
        with ZipFile(BytesIO(archive.read(f"modux-intellij-plugin/lib/{name}.jar"))) as jar:
            xml = jar.read("META-INF/plugin.xml").decode()
            assert f"<version>{version}</version>" in xml
            assert "modux-editor/modux-editor.js" in jar.namelist()
            return xml


base = sys.argv[1]
classic = descriptor(base)
modular = descriptor(base + ".1")
assert 'since-build="251"' in classic and 'until-build="261.*"' in classic
assert 'since-build="262"' in modular and 'until-build=' not in modular
for dependency in ("com.intellij.modules.jcef", "intellij.libraries.jcef", "intellij.platform.ui.jcef"):
    assert dependency in modular and dependency not in classic, dependency
print("Verified both bundled editors, IDE ranges and JCEF dependencies")
