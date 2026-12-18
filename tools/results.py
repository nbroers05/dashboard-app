# Counts of the last local test run, per class, and the failures. Usage: python tools/results.py
import glob, os, xml.etree.ElementTree as E
total = bad = 0
for f in sorted(glob.glob(os.path.join(os.path.dirname(os.path.abspath(__file__)), '../android/app/build/test-results/testDebugUnitTest/*.xml'))):
    r = E.parse(f).getroot(); n = int(r.get('tests')); b = int(r.get('failures')) + int(r.get('errors')); total += n; bad += b
    print(f"{r.get('name').split('.')[-1]}: {n} tests, {b} failed")
    for c in r.iter('testcase'):
        for x in list(c.findall('failure')) + list(c.findall('error')): print('  FAIL', c.get('name'), (x.get('message') or '')[:600])
print(f'{total} tests, {bad} failed')
raise SystemExit(bool(bad))
