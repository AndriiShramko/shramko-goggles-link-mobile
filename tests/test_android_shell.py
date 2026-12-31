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


def test_what_the_app_may_do_and_that_nothing_leaves_the_phone():
    manifest = re.sub(r'<!--.*?-->', '', (MAIN / 'AndroidManifest.xml').read_text(encoding='utf-8'), flags=re.S)
    asked = set(re.findall(r'<uses-permission[^>]*android:name="android\.permission\.(\w+)"', manifest))
    # a new permission is a decision of its own: add it here in the same change that says why
    assert asked == {'FOREGROUND_SERVICE', 'FOREGROUND_SERVICE_MEDIA_PROJECTION', 'POST_NOTIFICATIONS'}
    # "the recording stays on the phone": Android's backup would take it to the person's Google account
    assert 'android:allowBackup="false"' in manifest


def test_the_record_button_shows_only_where_it_works():
    page = (ROOT / 'ui' / 'index.html').read_text(encoding='utf-8')
    script = (ROOT / 'ui' / 'app.js').read_text(encoding='utf-8')
    box = re.search(r'<div id="record-box" hidden>(.*?)</div>', page, flags=re.S)
    assert box and 'id="record-test"' in box.group(1) and page.count('id="record-test"') == 1
    assert re.search(r"if \(window\.gogglesBridge[^)]*\) \{\s*document\.getElementById\('record-box'\)\.hidden = false", script)
