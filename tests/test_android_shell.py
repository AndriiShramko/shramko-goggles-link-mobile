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


def _body(code, name):
    """The body of one Kotlin function, one space between its words."""
    start = code.index('{', code.index('fun %s(' % name))
    depth = 0
    for at in range(start, len(code)):
        depth += {'{': 1, '}': -1}.get(code[at], 0)
        if depth == 0:
            return ' '.join(code[start + 1:at].split())
    raise AssertionError('%s has no end' % name)


# The gates of the phone's USB routes: libraries that nothing calls yet. They decide what a phone may ever send to
# people's goggles, so the app gets them only when a person has decided so and changed this file with it.
NOT_IN_THE_APP = ('duml', 'g3usb', 'guard', 'transport')


def _app():
    """Every Kotlin source that goes into the app or its helper module, without comments; no unit tests."""
    paths = [p for p in sorted((ROOT / 'android').rglob('*.kt'))
             if '/src/main/' in p.as_posix() and p.relative_to(ROOT / 'android').parts[0] not in NOT_IN_THE_APP]
    assert len(paths) > 5, 'the Android sources moved: this file reads nothing'
    return {p.name: _code(p) for p in paths}


def test_no_other_app_reaches_the_recording():
    manifest = re.sub(r'<!--.*?-->', '', (MAIN / 'AndroidManifest.xml').read_text(encoding='utf-8'), flags=re.S)
    parts = re.findall(r'<(activity|activity-alias|service|receiver|provider)\b([^>]*)>', manifest)
    names = {re.search(r'android:name="([^"]+)"', rest).group(1): (kind, 'android:exported="false"' in rest)
             for kind, rest in parts}
    # the screen the person opens is the only part other apps may start
    assert names.pop('.MainActivity') == ('activity', False)
    assert names and all(closed for _, closed in names.values()), names
    # a receiver made in code is open to every app before Android 13, and so is what it believes
    for name, code in _app().items():
        assert not re.search(r'\b(registerReceiver|sendBroadcast|BroadcastReceiver|RECEIVER_EXPORTED)\b', code), name


def test_the_app_does_not_use_the_usb_gates():
    android = ROOT / 'android'
    assert all(any((android / name / 'src' / 'main').rglob('*.kt')) for name in NOT_IN_THE_APP), 'a library moved'
    # the build: one module, no other project or folder of sources in it
    settings = _code(android / 'settings.gradle.kts')
    assert re.findall(r'\binclude(?:Build|Flat)?\b\s*\(?([^)\n]*)', settings) == ['":app"'], settings
    build = _code(android / 'app' / 'build.gradle.kts') + _code(android / 'build.gradle.kts')
    assert not re.search(r'\bproject\s*\(|\bprojects\.|\bfiles\s*\(|\bfileTree\s*\(|\.\./(?!ui\b)', build), build
    # the sources: no name of theirs, and no copy of a file of theirs
    app = {p.name: p.read_text(encoding='utf-8') for p in (android / 'app').rglob('*')
           if p.suffix in ('.kt', '.java') and '/build/' not in p.as_posix()}
    assert 'MainActivity.kt' in app
    for name, code in app.items():
        assert not re.search(r'\bgoggleslink\.(%s)\b' % '|'.join(NOT_IN_THE_APP), code), name
    theirs = {p.name for name in NOT_IN_THE_APP for p in (android / name / 'src' / 'main').rglob('*.kt')}
    assert not theirs & set(app), theirs & set(app)


def test_there_is_one_guard_and_one_gate():
    # two copies of a gate drift apart, and the looser one is the one that gets used
    found = {}
    for path in sorted((ROOT / 'android').rglob('*.kt')):
        if '/src/main/' in path.as_posix():
            package = re.search(r'(?m)^package (\S+)', path.read_text(encoding='utf-8')).group(1)
            found.setdefault(package, set()).add(path.relative_to(ROOT / 'android').parts[0])
            assert package.split('.')[-1] in NOT_IN_THE_APP or path.name not in ('Guard.kt', 'DumlGate.kt'), path
    for name in NOT_IN_THE_APP:
        assert found['org.shramko.goggleslink.' + name] == {name}
    names = [p.name for p in (ROOT / 'android').rglob('*.kt')]
    assert all(names.count(n) == 1 for n in ('DumlV1.kt', 'Guard.kt', 'FrameGuard.kt', 'Duml.kt', 'DumlGate.kt'))


def test_github_runs_the_tests_of_the_usb_gates():
    flow = (ROOT / '.github' / 'workflows' / 'check.yml').read_text(encoding='utf-8')
    loop = re.search(r'for module in ([\w ]+); do\s+gradle -p "android/\$module" [^\n]* test\n\s+done', flow)
    assert loop and set(loop.group(1).split()) == set(NOT_IN_THE_APP)
    really_ran = flow.split('- name: The tests really ran', 1)[1].split('- name:', 1)[0]
    for name in NOT_IN_THE_APP:
        assert 'android/%s/build/test-results/test/*.xml' % name in really_ran, name


def test_the_app_opens_no_usb_device():
    for name, code in _app().items():
        found = re.findall(r'\b(openDevice|openAccessory|claimInterface|bulkTransfer|controlTransfer|UsbRequest'
                           r'|UsbDeviceConnection|requestPermission)\b', code)
        assert not found, (name, found)


def test_the_serial_never_reaches_the_page():
    app = _app()
    detect = _body(app['MainActivity.kt'], 'detect')
    assert 'data.put("model", maskedProductName(result.device.productName))' in detect
    # the raw name is used nowhere else in the file that talks to the page, nor is the device it came from
    rest = app['MainActivity.kt'].replace('maskedProductName(result.device.productName)', '')
    assert 'productName' not in rest and 'result.device' not in rest
    for name, code in app.items():
        assert not re.search(r'\bserialNumber\b|\bLog\.|\bprintln\(', code), name


def test_an_outside_page_opens_in_the_browser_not_in_the_app():
    code = _app()['MainActivity.kt']
    # a page inside the WebView could call the bridge: record the screen, read the goggles' name
    assert _body(code, 'shouldOverrideUrlLoading') == (
        'val url = request.url if (url.host == WebViewAssetLoader.DEFAULT_DOMAIN) { return false } '
        'startActivity(Intent(Intent.ACTION_VIEW, url)) return true')
    assert re.findall(r'loadUrl\((.*)\)', code) == ['"https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/index.html"']


def test_the_end_of_one_test_does_not_stop_the_next():
    code = _app()['CaptureService.kt']
    assert set(re.findall(r'\bstopSelf\([^)]*\)', code)) == {'stopSelf(startId)'}


def test_one_test_at_a_time():
    app = _app()
    start = _body(app['CaptureService.kt'], 'start')
    assert start.startswith('if (running) return ') and start.endswith(' running = true'), start
    # and the service says so itself: Android may bring it up in a new process, where start() never ran
    assert _body(app['CaptureService.kt'], 'onStartCommand').startswith('running = true ')
    assert _body(app['CaptureService.kt'], 'report').startswith('if (status != "started") running = false ')
    assert '!CaptureService.running' in _body(app['MainActivity.kt'], 'requestRecord')
    assert 'startForegroundService' not in app['MainActivity.kt'], 'only CaptureService.start may start a test'


def test_a_failed_start_gives_everything_back():
    code = _app()['ScreenRecorder.kt']
    failed = _body(code, 'start').rsplit('catch (e: Exception)', 1)[1]
    steps = [failed.find(s) for s in ('opened?.close()', 'release()', 'part.delete()', 'onError(')]
    assert -1 not in steps and steps == sorted(steps), failed
    # the projection is Android's "this app sees your screen": it must not outlive the test
    release = _body(code, 'release')
    for given_back in ('virtualDisplay?.release()', 'codec?.release()', 'inputSurface?.release()', 'projection.stop()'):
        assert given_back in release, given_back


def test_the_recording_notice_is_asked_for_and_a_no_does_not_stop_the_test():
    code = _app()['MainActivity.kt']
    ask = _body(code, 'requestRecord')
    assert 0 <= ask.find('requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)') < ask.find('askForConsent()')
    answer = _body(code, 'onRequestPermissionsResult')
    assert answer.endswith('if (requestCode == REQUEST_NOTICES) askForConsent()'), answer


def test_the_person_can_find_and_delete_the_recording():
    app = _app()
    # one name, so the file that is shown, deleted and written again is the same file
    assert [n for n, c in app.items() if '.h264"' in c] == ['CaptureService.kt']
    assert 'CaptureService.recordingFile(this).delete()' in _body(app['MainActivity.kt'], 'deleteRecording')
    page = (ROOT / 'ui' / 'index.html').read_text(encoding='utf-8')
    script = (ROOT / 'ui' / 'app.js').read_text(encoding='utf-8')
    for part in ('record-file', 'record-path', 'record-delete'):
        assert page.count('id="%s"' % part) == 1 and "getElementById('%s')" % part in script, part
    # every command the page sends is one the app answers
    sent = set(re.findall(r"recordCommand\('(\w+)'\)", script)) | set(re.findall(r"cmd: '(\w+)'", script))
    assert sent == set(re.findall(r'"(\w+)" ->', _body(app['MainActivity.kt'], 'post'))) and 'delete_recording' in sent


def test_the_encoder_is_not_asked_for_low_latency():
    # Android's older encoder layer refuses the key for every encoder: no test could be recorded on such a phone
    assert 'LOW_LATENCY' not in _app()['ScreenRecorder.kt']


def test_there_is_one_copy_of_the_screen_and_it_hears_the_test():
    manifest = (MAIN / 'AndroidManifest.xml').read_text(encoding='utf-8')
    screen = re.search(r'<activity\b[^>]*android:name="\.MainActivity"[^>]*>', manifest).group(0)
    assert 'android:launchMode="singleTask"' in screen
    # a screen that Android makes anew listens at once, and its page asks whether a test runs
    assert 'CaptureService.listener = recordListener' in _body(_app()['MainActivity.kt'], 'onCreate')
    script = (ROOT / 'ui' / 'app.js').read_text(encoding='utf-8')
    assert "recordCommand('recording');" in script[script.index('function start()'):]


def test_a_failed_test_leaves_the_old_recording():
    code = _app()['ScreenRecorder.kt']
    assert re.findall(r'FileOutputStream\((\w+)\)', code) == ['part'] and 'file.delete()' not in code
    end = _body(code, 'finish')
    # it takes the old one's place only after it is known to hold pictures; else it goes away
    steps = [end.find(s) for s in ('failure ?: when {', 'part.length() == 0L ->', '!part.renameTo(file) ->', 'part.delete()', 'onError(', 'onFinished(')]
    assert -1 not in steps and steps == sorted(steps), end
    # a test cut short with the app is not left lying on the phone, where nobody would see it
    assert 'CaptureService.dropUnfinished(this)' in _body(_app()['MainActivity.kt'], 'onCreate')


def test_a_phone_without_a_capture_dialog_is_told_so():
    code = _app()['MainActivity.kt']
    assert re.search(r'try \{ startActivityForResult\(.*\) \} catch \(e: ActivityNotFoundException\) \{ asking = false '
                     r'emitRecord\("unsupported"\) \}', _body(code, 'askForConsent'))
    assert code.count('startActivityForResult(') == 1
    # the page has a sentence for every answer the app gives
    script = (ROOT / 'ui' / 'app.js').read_text(encoding='utf-8')
    for status in re.findall(r'emitRecord\("(\w+)"\)', code) + ['deleted', 'not_deleted']:
        assert re.search(r"\b%s: 'stream\.|=== '%s'" % (status, status), script), status


def test_a_running_test_is_not_deleted():
    assert _body(_app()['MainActivity.kt'], 'deleteRecording').startswith('if (CaptureService.running) return ')


def test_an_encoder_that_refused_is_given_back():
    code = _app()['ScreenRecorder.kt']
    # a phone has few encoders; one that is kept is missing for the second try and for every other app
    assert re.search(r'try \{ encoder\.configure\(.*\) \} catch \(e: Exception\) \{ encoder\.release\(\) throw e \}',
                     _body(code, 'configuredEncoder'))
    assert code.count('.configure(') == 1


def test_the_recording_ends_after_ten_seconds():
    code = _app()['ScreenRecorder.kt']
    assert re.search(r'const val TEST_DURATION_MS = 10_000L\b', code)
    assert 'stopHandler.postDelayed({ stop() }, TEST_DURATION_MS)' in _body(code, 'start')
    assert _body(code, 'stop').endswith('recording = false')
    # both when the encoder is silent and when it keeps giving pictures
    assert re.search(r'INFO_TRY_AGAIN_LATER\) \{ if \(!recording\) break', _body(code, 'drain'))
    assert _body(code, 'drain').endswith('encoder.releaseOutputBuffer(index, false) if (!recording) break }')
