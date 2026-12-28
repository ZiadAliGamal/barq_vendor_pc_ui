"""Programs of the graphics chip that browsers for Mac write, in the form that the layer's compiler takes (apps/BarqApps/mended/mac/shaders.h)."""
import shutil
import subprocess
from pathlib import Path

import pytest

HEADER = Path(__file__).resolve().parents[1] / 'apps/BarqApps/mended/mac/shaders.h'
MAIN = '''#include "%s"
int main(int count, char **words) {
    char *text = calloc(1, 1 << 20);
    if (!text || !fread(text, 1, (1 << 20) - 1, stdin)) return 2;
    char *made = count > 1 && words[1][0] == 'u' ? without_unused_pointers(text) : without_array_pointers(text);
    if (made) fputs(made, stdout);
    int result = !made;
    free(made), free(text);
    return result;
}
''' % HEADER

pytestmark = pytest.mark.skipif(not shutil.which('cc'), reason='there is no C compiler')


@pytest.fixture(scope='module')
def tool(tmp_path_factory):
    folder = tmp_path_factory.mktemp('shaders')
    (folder / 'main.c').write_text(MAIN)
    subprocess.run(['cc', '-Wall', '-Wextra', '-Werror', '-fsanitize=address,undefined', '-g', '-o', folder / 'tool', folder / 'main.c'], check=True)

    def run(text, kind='a'):
        done = subprocess.run([folder / 'tool', kind], input=text, capture_output=True, text=True)
        assert not done.stderr
        return done.stdout if done.returncode == 0 else None
    return run


def test_a_pointer_to_an_array_points_to_its_first_element(tool):
    assert tool('struct a { const device array<uint, 1>* m_1; };\nuint f(a x, uint i) { return (*x.m_1)[(i & 3u)] + (*x.m_2)[i]; }') == \
        'struct a { const device uint* m_1; };\nuint f(a x, uint i) { return x.m_1[(i & 3u)] + (*x.m_2)[i]; }'


def test_an_array_that_something_points_to_becomes_one_of_the_older_kind(tool):
    assert tool('void g(const device array<float, 1>* const p); struct b { array<float, 1> m; array<int, 4> n; };\n'
                'void f(c v) { array<float2, 3> w = array<float2, 3>{float2(1), float2(2)}; g((&(*v.b).m)); h(&w); }') == \
        ('void g(const device float* const p); struct b { float m[ 1]; array<int, 4> n; };\n'
         'void f(c v) { float2 w[ 3] = {float2(1), float2(2)}; g((&(*v.b).m[0])); h(&w[0]); }')


def test_browsers_before_2026_have_an_array_of_their_own(tool):
    assert tool('struct tint_array { T elements[N]; }; struct s { thread tint_array<float2, 3>* m; };') == \
        'struct tint_array { T elements[N]; }; struct s { thread float2* m; };'


def test_what_has_no_such_pointer_stays_as_it_is(tool):
    assert tool('kernel void f(device uint* a [[buffer(0)]]) { array<uint, 2> b = array<uint, 2>{1u, 2u}; a[0] = b[1] & b[0]; }') is None


def test_a_pointer_that_nothing_uses_goes(tool):
    text = 'struct s {\n  sampler tint_member_1;\n  const constant tint_struct_3* tint_member_13;\n  const constant uint* tint_member_1300;\n};\nuint f(s x) { return *x.tint_member_1300; }'
    assert tool(text, 'u') == text.replace('  const constant tint_struct_3* tint_member_13;', '')
    assert tool(text.replace('tint_member_13;', 'tint_member_1300;'), 'u') is None
