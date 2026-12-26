#!/usr/bin/env python3
import pathlib
import sys

base = pathlib.Path(sys.argv[1]) / "java/src/org/futo/inputmethod/latin/uix/settings"


def replace(name, old, new):
    path = base / name
    text = path.read_text()
    if text.count(old) != 1:
        sys.exit(f"{name}: expected exactly one match for {old!r}")
    path.write_text(text.replace(old, new))


replace(
    "Hooks.kt",
    "            context.dataStore.data.first()\n",
    "            if (bbCanary() == \"hang\") kotlinx.coroutines.awaitCancellation()\n"
    "            context.dataStore.data.first()\n",
)
replace(
    "Hooks.kt",
    "@Composable\nfun DataStoreCacheProvider(",
    "internal fun bbCanary(): String = Class.forName(\"android.os.SystemProperties\")\n"
    "    .getMethod(\"get\", String::class.java).invoke(null, \"debug.bb.canary\") as String\n"
    "\n"
    "@Composable\nfun DataStoreCacheProvider(",
)
replace(
    "SettingsActivity.kt",
    "        setContent {\n            DataStoreCacheProvider {",
    "        setContent {\n            if (bbCanary() != \"blank\") DataStoreCacheProvider {",
)
