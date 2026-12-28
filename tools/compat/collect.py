#!/usr/bin/env python3
"""Downloads the extensions the in-app market lists, for the compatibility scan (README.md).

usage: collect.py {cloudstream,aniyomi,mihon} OUT_DIR [--market URL] [--limit N]

The lists are the ones Yumeiro shows in Settings → Providers and the Market: the `extensions` data branch
(index.json for CloudStream, sources.json for the Aniyomi and Mihon repositories). OUT_DIR/index.json gets
[[file, url, owner, name], ...]; files already downloaded are reused, so a rerun only fetches new ones.
"""
import argparse
import concurrent.futures as cf
import hashlib
import json
import os
import urllib.request

MARKET = 'https://raw.githubusercontent.com/siamform/yumeiro/extensions'
UA = {'User-Agent': 'Yumeiro-compat-scan'}


def get(url, timeout=60):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=timeout) as r:
        return r.read()


def cloudstream_jobs(market):
    """(url, owner, name) of every enabled CloudStream plugin in the market, one per url."""
    jobs = {}
    for e in json.loads(get(market + '/index.json'))['extensions']:
        if e.get('url') and e.get('status', 1) != 0:
            jobs.setdefault(e['url'], ((e.get('repoName') or '?'), e.get('internalName') or e.get('name')))
    return [(u, o, n) for u, (o, n) in jobs.items()]


def tachi_jobs(market, kind):
    """(url, owner, pkg) of every extension APK in the market's [kind] repositories (Tachiyomi index format)."""
    jobs = {}
    for repo in json.loads(get(market + '/sources.json')).get(kind, []):
        url = repo.get('url', '')
        try:
            entries = json.loads(get(url))
        except (OSError, ValueError) as e:
            print('skip repository', url, type(e).__name__)
            continue
        base = url.rsplit('/', 1)[0]
        for e in entries if isinstance(entries, list) else []:
            if isinstance(e, dict) and e.get('apk'):
                jobs.setdefault(f"{base}/apk/{e['apk']}", (repo.get('owner', '?'), e.get('pkg') or e['apk']))
    return [(u, o, n) for u, (o, n) in jobs.items()]


def download(out_dir, job):
    url, owner, name = job
    path = os.path.join(out_dir, hashlib.sha1(url.encode()).hexdigest()[:16] + '.zip')
    if not os.path.exists(path):
        try:
            data = get(url)
        except OSError:
            return None
        with open(path, 'wb') as f:
            f.write(data)
    return [path, url, owner, name]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('kind', choices=['cloudstream', 'aniyomi', 'mihon'])
    ap.add_argument('out')
    ap.add_argument('--market', default=MARKET)
    ap.add_argument('--limit', type=int, default=0, help='first N only (0 = all)')
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    jobs = cloudstream_jobs(a.market) if a.kind == 'cloudstream' else tachi_jobs(a.market, a.kind)
    if a.limit:
        jobs = jobs[:a.limit]
    with cf.ThreadPoolExecutor(16) as ex:
        index = [r for r in ex.map(lambda j: download(a.out, j), jobs) if r]
    with open(os.path.join(a.out, 'index.json'), 'w') as f:
        json.dump(index, f)
    print(f'{a.kind}: {len(index)} of {len(jobs)} downloaded')


if __name__ == '__main__':
    main()
