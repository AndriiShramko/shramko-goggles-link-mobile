"""The Build screen opens two doors (no-code with an AI agent, and programmers), and every repo link of the
prototype points to this repository, not to the main project's tracker or contributor files."""
import json
import re
from pathlib import Path

UI = Path(__file__).resolve().parent.parent / 'ui'


def _build_screen():
    html = (UI / 'index.html').read_text(encoding='utf-8')
    m = re.search(r'<section class="screen" id="scr-build".*?</section>', html, re.S)
    assert m, 'Build screen missing'
    return html, m.group(0)


def test_build_screen_has_both_doors():
    _, build = _build_screen()
    for key in ('build.ai_title', 'build.ai_s2', 'build.dev_title', 'build.dev_plan'):
        assert f'data-i18n="{key}"' in build, key
    en = json.loads((UI / 'i18n' / 'en.json').read_text(encoding='utf-8'))
    assert en['build.ai_title'] == 'No code? Your AI agent can do it'
    assert 'Give this to your AI agent' in en['build.ai_s2']


def test_repo_links_point_to_this_repository():
    html, _ = _build_screen()
    # the prototype's own files (CONTRIBUTING, LICENSE, warnings, label filters) live in this repository; a task that
    # really belongs to the main program (an issue there, such as the ecosystem feed) may link its issue page
    wrong = [u for u in re.findall(r'https://github\.com/AndriiShramko/shramko-goggles-link/[^"]*', html)
             if not re.fullmatch(r'https://github\.com/AndriiShramko/shramko-goggles-link/issues/\d+', u)]
    assert not wrong, wrong
