"""The Android shell's source, checked on any computer: no JDK, no Android SDK, no phone.

These are rules a build does not catch: Android 14 throws at run time when a capture starts without a callback, and
a permission or a backup flag changes what leaves the phone without any error. The Kotlin unit tests in
android/app/src/test need Gradle and an Android SDK; this file does not replace them.
Run: python -m pytest -q tests. Part of Shramko Goggles Link Mobile (AGPL-3.0-or-later).
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAIN = ROOT / 'android' / 'app' / 'src' / 'main'


def _code(path):
    """A Kotlin source without its comments, so a rule named only in a comment does not count as kept."""
    text = path.read_text(encoding='utf-8')
    return re.sub(r'(?m)(^|\s)//.*$', '', re.sub(r'/\*.*?\*/', '', text, flags=re.S))


def test_a_capture_registers_its_callback_before_the_virtual_display():
    users = [p for p in sorted(MAIN.rglob('*.kt')) if '.createVirtualDisplay(' in _code(p)]
    assert users, 'no file starts a capture any more: remove this test with it'
    for path in users:
        code = _code(path)
        register = code.find('.registerCallback(')
        assert 0 <= register < code.find('.createVirtualDisplay('), path.name
        assert re.search(r'MediaProjection\.Callback\(\)\s*\{\s*override fun onStop\(\)\s*\{\s*\S*stop\(\)', code), path.name
