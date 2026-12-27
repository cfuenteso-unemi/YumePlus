#!/usr/bin/env python3
"""Which classes, methods and fields that plugins call does a host app not provide? (README.md)

usage: linkscan.py --host YUMEIRO.apk [--ref COMPETITOR.apk] --index DIR/index.json --out report.json [--summary s.md]

A plugin (.cs3 or extension APK) links against the app that loads it. When R8 renames or drops a library class the
plugin uses, the plugin fails at runtime with NoClassDefFoundError / NoSuchMethodError. This walks every reference a
plugin makes to a class it doesn't define itself and checks the host defines it (members are looked up through
superclasses and interfaces). Android framework packages are assumed present.

With --ref, the report also lists the Yumeiro-only gaps: references the competitor app resolves and Yumeiro doesn't.
Those are the ones to fix (a plugin broken on its own app too is the plugin's problem).
"""
import argparse
import collections
import json
import zipfile

import dexrefs

FRAMEWORK = ('Ljava/', 'Ljavax/', 'Landroid/', 'Ldalvik/', 'Lorg/json/', 'Lorg/w3c/', 'Lorg/xml/', 'Lsun/',
             'Llibcore/', 'Lcom/android/', 'Ljdk/', 'Lorg/xmlpull/', 'Lorg/apache/http/', 'Lorg/apache/harmony/',
             'Lorg/ccil/cowan/tagsoup/')
ANNOTATIONS = ('Lorg/jetbrains/annotations/', 'Landroidx/annotation/', 'Ljavax/annotation/',
               'Lkotlin/jvm/internal/SourceDebugExtension;')
OBJECT_METHODS = {'<init>()V', 'equals(Ljava/lang/Object;)Z', 'hashCode()I', 'toString()Ljava/lang/String;',
                  'getClass()Ljava/lang/Class;', 'clone()Ljava/lang/Object;', 'finalize()V', 'notify()V',
                  'notifyAll()V', 'wait()V', 'wait(J)V', 'wait(JI)V'}


def classes_of(path):
    out = {}
    for d in dexrefs.dex_files(path):
        out.update(d.classes())
    return out


def element(descriptor):
    """The class an (array) type descriptor names, or None for primitives."""
    t = descriptor.lstrip('[')
    return t if t.startswith('L') else None


class Host:
    def __init__(self, path):
        self.classes = classes_of(path)

    def has_member(self, cls, key, kind, own):
        """True / False, or None when the class chain leaves both host and plugin (not decidable)."""
        seen, todo = set(), [cls]
        while todo:
            c = todo.pop()
            if c is None or c in seen:
                continue
            seen.add(c)
            info = own.get(c) or self.classes.get(c)
            if info is None:
                if c == 'Ljava/lang/Object;':
                    continue
                return True if c.startswith(FRAMEWORK) else None
            if key in info[kind]:
                return True
            todo.append(info['super'])
            todo.extend(info['ifs'])
        return kind == 'm' and key in OBJECT_METHODS

    def problems(self, own, refs):
        """Sorted 'C class' / 'M class->member' / 'F class->field' strings this host can't resolve."""
        types, methods, fields = refs
        out = set()
        for t in types:
            c = element(t)
            if c and c not in own and not c.startswith(FRAMEWORK + ANNOTATIONS) and c not in self.classes:
                out.add('C ' + c)
        for kind, members in (('m', methods), ('f', fields)):
            for cls, name, sig in members:
                c = element(cls)
                if not c or c in own or c.startswith(FRAMEWORK) or c not in self.classes:
                    continue
                key = name + sig if kind == 'm' else name + ':' + sig
                if self.has_member(c, key, kind, own) is False:
                    out.add(f"{kind.upper()} {c}->{key}")
        return sorted(out)


def plugin(path):
    own, types, methods, fields = {}, set(), set(), set()
    for d in dexrefs.dex_files(path):
        own.update(d.classes())
        t, m, f = d.references()
        types |= t
        methods |= m
        fields |= f
    return own, (types, methods, fields)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--host', required=True)
    ap.add_argument('--ref')
    ap.add_argument('--index', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--summary')
    a = ap.parse_args()
    host = Host(a.host)
    ref = Host(a.ref) if a.ref else None
    with open(a.index) as f:
        index = json.load(f)
    broken, only, unreadable = {}, {}, 0
    for path, url, owner, name in index:
        try:
            own, refs = plugin(path)
        except (zipfile.BadZipFile, OSError, ValueError, IndexError, KeyError):
            unreadable += 1
            continue
        pid = f'{owner}/{name}'
        mine = host.problems(own, refs)
        if mine:
            broken[pid] = mine
        if ref and mine:
            theirs = set(ref.problems(own, refs))
            gap = [p for p in mine if p not in theirs]
            if gap:
                only[pid] = {'url': url, 'missing': gap}
    by_ref = collections.Counter(p for v in only.values() for p in v['missing'])
    report = {'plugins': len(index), 'unreadable': unreadable, 'broken': len(broken), 'yumeiro_only': len(only),
              'yumeiro_only_refs': dict(by_ref.most_common()), 'yumeiro_only_plugins': only, 'broken_plugins': broken}
    with open(a.out, 'w') as f:
        json.dump(report, f, indent=1)
    lines = [f"Plugins {len(index)}, unreadable {unreadable}, unresolved references {len(broken)}"
             + (f", Yumeiro-only gaps {len(only)}" if ref else '')]
    for r, n in by_ref.most_common(30):
        lines.append(f'- {n} plugin(s): `{r[:160]}`')
    text = '\n'.join(lines) + '\n'
    print(text)
    if a.summary:
        with open(a.summary, 'a') as f:
            f.write(text)


if __name__ == '__main__':
    main()
