"""Breaks the app's source on purpose so the test can show it notices. CI only."""
import sys
from pathlib import Path

ROOT = Path(sys.argv[1]) / "java/src/org/futo/inputmethod/latin/uix"


def replace(path, old, new):
    text = path.read_text()
    if text.count(old) != 1:
        raise SystemExit(f"{path}: expected exactly one match for {old!r}, found {text.count(old)}")
    path.write_text(text.replace(old, new))


kind = sys.argv[2]
if kind == "hang":
    replace(
        ROOT / "settings/Hooks.kt",
        "        runBlocking {\n            context.dataStore.data.first()\n",
        "        runBlocking {\n"
        "            if (context is android.inputmethodservice.InputMethodService) kotlinx.coroutines.awaitCancellation()\n"
        "            context.dataStore.data.first()\n",
    )
elif kind == "blank":
    replace(
        ROOT / "UixManager.kt",
        "private fun ProvidersAndWrapper(content: @Composable () -> Unit) {\n",
        "private fun ProvidersAndWrapper(content: @Composable () -> Unit) {\n"
        "        if (latinIME.packageName.isNotEmpty()) {\n"
        "            Box(Modifier.fillMaxSize()) {\n"
        "                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(320.dp).background(Color.DarkGray))\n"
        "            }\n"
        "            return\n"
        "        }\n",
    )
else:
    raise SystemExit(f"unknown canary {kind}")
