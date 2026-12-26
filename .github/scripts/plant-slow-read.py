#!/usr/bin/env python3
import pathlib
import sys

path = pathlib.Path(sys.argv[1]) / "java/src/org/futo/inputmethod/latin/uix/Settings.kt"
old = "                migrations = listOf(),\n"
new = """                migrations = listOf(object : androidx.datastore.core.DataMigration<Preferences> {
                    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
                        kotlinx.coroutines.delay(3000)
                        return false
                    }
                    override suspend fun migrate(currentData: Preferences) = currentData
                    override suspend fun cleanUp() {}
                }),
"""
text = path.read_text()
if text.count(old) != 1:
    sys.exit("expected exactly one empty migrations list in Settings.kt")
path.write_text(text.replace(old, new))
print("the first settings read now takes 3 seconds")
