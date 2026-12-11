"""Checks every pull request gets in CI: the JSON files and the texts of the phone prototype UI.

Standard library only (Python 3.9 or newer), no install step. What it checks:
1. every *.json file of the repo parses;
2. every ui/i18n/<lang>.json has exactly the keys of ui/i18n/en.json, and no value is empty;
3. ui/ecosystem.json has what every app of the family reads: schema 1, unique ids, known status codes, an English
   name and line, https links (or ISSUE:<slug> tokens of tasks not posted yet), exactly one "self" entry;
4. no wording we cannot stand behind: promises like "fully reversible", latency or frame-rate numbers, release dates
   (the same list as tests/test_start_notice.py of the main project, AndriiShramko/shramko-goggles-link).

Run from the repo root:
    python tools/check_ui.py              exit 0 = fine, exit 1 = faults, one per line
    python tools/check_ui.py --selftest   plants one fault at a time in a copy and checks each is caught
    python tools/check_ui.py --root DIR   checks another checkout

Part of Shramko Goggles Link Mobile, AGPL-3.0-or-later.
"""
import argparse
import json
import re
import shutil
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SKIP_DIRS = {'.git', 'node_modules', 'build', '.gradle', 'DerivedData'}
STATUSES = {'released', 'beta', 'alpha', 'experimental', 'community', 'in_development', 'research', 'prototype',
            'not_supported', 'open'}
TOKEN = re.compile(r'^(ISSUE|TODO):[a-z0-9-]+$')
BANNED = ['no root', 'fully reversible', 'no permanent modification', '100% safe', 'cannot harm', 'read before you']
LATENCY_NUMBER = re.compile(r'\d+(\.\d+)?\s*(ms|milliseconds?)\b|latency[^.\n]{0,30}\d', re.I)
FPS_NUMBER = re.compile(r'\d+\s*fps\b', re.I)
FUTURE_DATE = re.compile(r'\b(1\.[4-9]|[2-9]\.\d+)(\.\d+)?\b[^.\n]{0,40}\b(20\d\d|january|february|march|april|'
                         r'may|june|july|august|september|october|november|december)\b', re.I)


def wording_faults(text):
    """Banned phrases, latency or fps numbers and version-plus-date promises found in one text."""
    low = text.lower()
    found = [b for b in BANNED if b in low]
    found += [m.group(0) for rx in (LATENCY_NUMBER, FPS_NUMBER, FUTURE_DATE) for m in rx.finditer(text)]
    return found


def json_files(root):
    for path in sorted(root.rglob('*.json')):
        if not SKIP_DIRS.intersection(path.relative_to(root).parts):
            yield path


def load_all(root):
    """(parsed files by relative path, faults) for every JSON file of the repo."""
    data, faults = {}, []
    for path in json_files(root):
        rel = path.relative_to(root).as_posix()
        try:
            data[rel] = json.loads(path.read_text(encoding='utf-8'))
        except (ValueError, UnicodeDecodeError) as exc:
            faults.append(f'{rel}: not valid JSON ({exc})')
    return data, faults


def key_faults(data):
    en = data.get('ui/i18n/en.json')
    if not isinstance(en, dict):
        return ['ui/i18n/en.json: missing or not an object']
    faults = []
    for rel in sorted(k for k in data if k.startswith('ui/i18n/')):
        strings = data[rel]
        if not isinstance(strings, dict):
            faults.append(f'{rel}: not an object')
            continue
        faults += [f'{rel}: missing key {k}' for k in sorted(set(en) - set(strings))]
        faults += [f'{rel}: key not in en.json {k}' for k in sorted(set(strings) - set(en))]
        faults += [f'{rel}: empty value {k}' for k, v in sorted(strings.items()) if not isinstance(v, str) or not v.strip()]
    return faults


def _texts(field):
    if isinstance(field, str):
        return [field]
    if isinstance(field, dict):
        return [v for v in field.values() if isinstance(v, str)]
    return []


def ecosystem_faults(eco):
    if not isinstance(eco, dict) or eco.get('schema') != 1 or not isinstance(eco.get('projects'), list):
        return ['ui/ecosystem.json: needs "schema": 1 and a "projects" list']
    faults, ids = [], []
    for p in eco['projects']:
        pid = p.get('id', '?')
        ids.append(pid)
        where = f'ui/ecosystem.json {pid}'
        if p.get('status') not in STATUSES:
            faults.append(f'{where}: unknown status {p.get("status")!r}')
        name = p.get('name') if isinstance(p.get('name'), dict) else {'en': p.get('name')}
        if not str(name.get('en') or '').strip() or not str((p.get('line') or {}).get('en') or '').strip():
            faults.append(f'{where}: needs an English name and line')
        urls = [p.get('url', '')] + ([p['join'].get('url', '')] if isinstance(p.get('join'), dict) else [])
        faults += [f'{where}: link must be https or ISSUE:<slug>: {u!r}' for u in urls
                   if not (str(u).startswith('https://') or TOKEN.match(str(u)))]
        faults += [f'{where}: unknown platform status {pl.get("status")!r}' for pl in p.get('platforms', [])
                   if pl.get('status') not in STATUSES]
    if len(ids) != len(set(ids)):
        faults.append('ui/ecosystem.json: ids are not unique')
    if sum(1 for p in eco['projects'] if p.get('self')) != 1:
        faults.append('ui/ecosystem.json: exactly one project needs "self": true')
    return faults


def text_faults(data):
    faults = []
    for rel in sorted(k for k in data if k.startswith('ui/i18n/')):
        for key, value in (data[rel] if isinstance(data[rel], dict) else {}).items():
            faults += [f'{rel} {key}: wording {w!r}' for w in wording_faults(str(value))]
    eco = data.get('ui/ecosystem.json') or {}
    for p in eco.get('projects', []) if isinstance(eco, dict) else []:
        fields = [p.get('line'), p.get('name'), (p.get('join') or {}).get('text'), *(p.get('features') or [])]
        for text in (t for f in fields for t in _texts(f)):
            faults += [f'ui/ecosystem.json {p.get("id")}: wording {w!r}' for w in wording_faults(text)]
    return faults


def check(root):
    data, faults = load_all(root)
    faults += key_faults(data)
    if 'ui/ecosystem.json' in data:
        faults += ecosystem_faults(data['ui/ecosystem.json'])
    else:
        faults.append('ui/ecosystem.json: missing')
    return faults + text_faults(data)


def _edit_json(path, change):
    obj = json.loads(path.read_text(encoding='utf-8'))
    change(obj)
    path.write_text(json.dumps(obj, ensure_ascii=False), encoding='utf-8')


def selftest(root):
    """Each planted fault must be reported on an otherwise clean copy of ui/."""
    if check(root):
        print('selftest: the repo itself has faults, fix them first')
        return 1
    first_key = next(iter(json.loads((root / 'ui/i18n/en.json').read_text(encoding='utf-8'))))
    plants = {
        'missing key': lambda d: _edit_json(d / 'ui/i18n/pl.json', lambda o: o.pop(first_key)),
        'key not in en.json': lambda d: _edit_json(d / 'ui/i18n/uk.json', lambda o: o.update({'zz.extra': 'x'})),
        'empty value': lambda d: _edit_json(d / 'ui/i18n/ru.json', lambda o: o.update({first_key: ' '})),
        'not valid JSON': lambda d: (d / 'ui/broken.json').write_text('{"a": 1,}', encoding='utf-8'),
        'unknown status': lambda d: _edit_json(d / 'ui/ecosystem.json',
                                               lambda o: o['projects'][0].update({'status': 'works'})),
        'link must be https': lambda d: _edit_json(d / 'ui/ecosystem.json',
                                                   lambda o: o['projects'][0].update({'url': 'http://example.org'})),
        'wording': lambda d: _edit_json(d / 'ui/i18n/en.json',
                                        lambda o: o.update({first_key: 'Fully reversible, 20 ms latency, 60 fps'})),
    }
    missed = []
    for label, plant in plants.items():
        with tempfile.TemporaryDirectory() as tmp:
            copy = Path(tmp)
            shutil.copytree(root / 'ui', copy / 'ui')
            plant(copy)
            if not any(label in f for f in check(copy)):
                missed.append(label)
    for label in missed:
        print(f'selftest: planted fault not caught: {label}')
    print(f'selftest: {len(plants) - len(missed)} of {len(plants)} planted faults caught')
    return 1 if missed else 0


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument('--root', type=Path, default=ROOT)
    ap.add_argument('--selftest', action='store_true')
    args = ap.parse_args(argv)
    root = args.root.resolve()
    if args.selftest:
        return selftest(root)
    faults = check(root)
    for fault in faults:
        print(fault)
    print(f'check_ui: {len(list(json_files(root)))} JSON files, {len(faults)} faults')
    return 1 if faults else 0


if __name__ == '__main__':
    sys.exit(main())
