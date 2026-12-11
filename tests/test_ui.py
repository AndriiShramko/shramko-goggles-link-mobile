"""The phone prototype UI (ui/): texts, languages, the project list and honest wording.

Moved here with the prototype from the main project (AndriiShramko/shramko-goggles-link, tests/test_mobile_ui.py).
What it guards on top of tools/check_ui.py (which CI runs): the English text written in index.html equals
i18n/en.json (index.html is the fallback when a browser cannot read the JSON from disk); every key the script uses
exists; the prototype banner and the disabled Start stay; nothing is loaded from the network.
Run: python -m pytest -q tests. Part of Shramko Goggles Link Mobile (AGPL-3.0-or-later).
"""
import importlib.util
import json
import re
from html.parser import HTMLParser
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UI = ROOT / 'ui'
LANGS = ('en', 'pl', 'uk', 'ru')

_spec = importlib.util.spec_from_file_location('check_ui', ROOT / 'tools' / 'check_ui.py')
check_ui = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(check_ui)


class _Texts(HTMLParser):
    """data-i18n key -> the element's own text (data-i18n is only on leaf elements), plus data-i18n-aria keys."""

    def __init__(self):
        super().__init__()
        self.texts, self.aria, self._key, self._buf = [], [], None, []

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if a.get('data-i18n-aria'):
            self.aria.append(a['data-i18n-aria'])
        if a.get('data-i18n'):
            self._key, self._buf = a['data-i18n'], []

    def handle_data(self, data):
        if self._key:
            self._buf.append(data)

    def handle_endtag(self, tag):
        if self._key:
            self.texts.append((self._key, ' '.join(''.join(self._buf).split())))
            self._key = None


def text_mismatches(html, strings):
    """(key, html text, json text) for every data-i18n element whose English text differs from the JSON."""
    p = _Texts()
    p.feed(html)
    bad = [(k, v, strings.get(k)) for k, v in p.texts if ' '.join(str(strings.get(k, '')).split()) != v]
    return bad + [(k, '(aria)', None) for k in p.aria if k not in strings]


def _load(name):
    return json.loads((UI / name).read_text(encoding='utf-8'))


STRINGS = {lang: _load(f'i18n/{lang}.json') for lang in LANGS}
ECO = _load('ecosystem.json')
HTML = (UI / 'index.html').read_text(encoding='utf-8')
JS = (UI / 'app.js').read_text(encoding='utf-8')


def test_the_ci_check_is_clean():
    assert check_ui.check(ROOT) == []


def test_html_english_equals_en_json():
    assert text_mismatches(HTML, STRINGS['en']) == []


def test_every_key_the_page_uses_exists():
    en = STRINGS['en']
    used = set(re.findall(r"\bt\('([a-z0-9_.]+)'\)", JS))
    used |= {'status.' + s for s in check_ui.STATUSES} | {'connect.a_title', 'connect.b_title'}
    for p in ECO['projects']:
        used |= {'platform.' + pl['id'] for pl in p.get('platforms', [])}
        used |= {'status.' + pl['status'] for pl in p.get('platforms', [])}
    assert sorted(k for k in used if k not in en) == []


def test_prototype_banner_and_disabled_start():
    for lang in LANGS:
        assert STRINGS[lang]['banner'].strip() and STRINGS[lang]['stream.start_note'] == STRINGS[lang]['banner']
    head = HTML.split('<main', 1)[0]
    assert 'data-i18n="banner"' in head        # outside <main>: on every screen
    assert re.search(r'<button class="btn primary big" type="button" disabled', HTML)
    assert STRINGS['en']['banner'] == 'Prototype: does not stream yet'


def test_nothing_loaded_from_the_network():
    css = (UI / 'styles.css').read_text(encoding='utf-8')
    assert not re.search(r'<(script|link|img|iframe)[^>]+(src|href)="(https?:)?//', HTML)
    assert not re.search(r'@import|url\(\s*["\']?(https?:)?//', css)
    assert 'fetch(' in JS and not re.search(r"fetch\(\s*['\"]https?:", JS)


def test_the_checks_catch_planted_faults():
    planted = '<p data-i18n="a">Hello</p><a data-i18n-aria="gone" href="#">x</a>'
    assert text_mismatches(planted, {'a': 'Hallo'}) == [('a', 'Hello', 'Hallo'), ('gone', '(aria)', None)]
    assert text_mismatches(planted, {'a': 'Hello', 'gone': 'G'}) == []
    assert check_ui.wording_faults('Fully reversible, 20 ms latency, 60 fps')
    assert check_ui.selftest(ROOT) == 0
