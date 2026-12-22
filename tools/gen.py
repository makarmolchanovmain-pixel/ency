# -*- coding: utf-8 -*-
import json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from data import *

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
LANG = os.path.join(ROOT, "src/main/resources/assets/ency/lang")
JAVA = os.path.join(ROOT, "src/client/java/com/ency/client/Data.java")
os.makedirs(LANG, exist_ok=True); os.makedirs(os.path.dirname(JAVA), exist_ok=True)

lang = {
 "ency.title": "Энциклопедия", "ency.subtitle": "всё о зачарованиях, эффектах, зельях и еде",
 "ency.close": "Закрыть", "ency.hint": "↑↓ запись   ←→ раздел   1-4 разделы   колесо: прокрутка",
 "ency.count": "Записей: %s",
 "ency.cat.0": "Зачарования", "ency.cat.1": "Эффекты", "ency.cat.2": "Зелья", "ency.cat.3": "Еда",
 "ency.maxlevel": "Максимальный уровень", "ency.kind": "Тип эффекта",
 "ency.duration": "Длительность", "ency.instant": "мгновенно",
 "ency.hunger": "Голод", "ency.saturation": "Насыщение",
 "ency.recipe": "Варка", "ency.result": "Готовое зелье",
 "ency.label.0.1": "Применяется к", "ency.label.0.2": "Не сочетается с", "ency.label.0.3": "Как получить",
 "ency.label.1.1": "Где получить",
 "ency.label.2.1": "Рецепт",
 "ency.label.3.1": "Заметка",
 "item.ency.book": "Энциклопедия", "item.ency.book.tooltip": "ПКМ: открыть энциклопедию",
 "key.ency.open": "Открыть энциклопедию", "key.category.ency.main": "Энциклопедия",
}
for g, (n, c) in GROUPS.items(): lang[f"ency.group.{g}"] = n
for k, v in KIND.items(): lang[f"ency.kind.{k}"] = v

# ---- порядок в списках ----
GROUP_ORDER = ["armor", "weapon", "spear", "tool", "ranged", "trident", "mace", "rod", "util", "curse"]
ENCH = sorted(ENCH, key=lambda e: GROUP_ORDER.index(e[3]))                       # по типу предмета, внутри как в data.py
EFFECTS = sorted(EFFECTS, key=lambda e: e[2])                                     # плюсовые, минусовые, нейтральные
def _pot_key(p):
    if p[0] == "modifiers": return (0, 0)                                         # усилители первыми
    if p[6] == "": return (1, 0)                                                  # основа (грубое зелье)
    if p[6] == 0: return (2, 0)                                                   # мгновенные: исцеление, вред
    return (3, -p[6])                                                             # дальше от долгих к коротким
POTIONS = sorted(POTIONS, key=_pot_key)
FOOD = sorted(FOOD, key=lambda f: (-f[2], -f[3]))                                 # от самой сытной к самой слабой

rows = []  # (cat, id, accent, icon, a, b, chain)
def add(cat, eid, accent, icon, a, b, chain=()):
    rows.append((cat, eid, accent, icon, a, b, list(chain)))

for (i, n, mx, g, icon, ap, cf, ob, ds) in ENCH:
    eid = "e_" + i
    lang[f"ency.{eid}.name"] = n; lang[f"ency.{eid}.desc"] = ds
    lang[f"ency.{eid}.l1"] = ap; lang[f"ency.{eid}.l2"] = cf; lang[f"ency.{eid}.l3"] = ob
    lang[f"ency.{eid}.group"] = GROUPS[g][0]
    add(0, eid, GROUPS[g][1], icon, mx, 0)
for (i, n, kind, icon, ds, src) in EFFECTS:
    eid = "f_" + i
    lang[f"ency.{eid}.name"] = n; lang[f"ency.{eid}.desc"] = ds; lang[f"ency.{eid}.l1"] = src
    add(1, eid, KIND_COLOR[kind], icon, kind, 0)
for (i, n, col, icon, chain, rec, dur, ds) in POTIONS:
    eid = "p_" + i
    lang[f"ency.{eid}.name"] = n; lang[f"ency.{eid}.desc"] = ds; lang[f"ency.{eid}.l1"] = rec
    add(2, eid, col, icon, dur if dur != "" else -1, 0, chain)
for (i, n, hu, sa, icon, note) in FOOD:
    eid = "d_" + i
    lang[f"ency.{eid}.name"] = n; lang[f"ency.{eid}.desc"] = note
    add(3, eid, 0xE0A040, icon, hu, int(round(sa * 10)))

for name in ("ru_ru.json", "en_us.json"):
    with open(os.path.join(LANG, name), "w", encoding="utf-8") as f:
        json.dump(lang, f, ensure_ascii=False, indent=1); f.write("\n")

j = ["package com.ency.client;", "", "import java.util.ArrayList;", "import java.util.List;", "",
     "/** Данные энциклопедии. Файл создаёт tools/gen.py, руками его править не нужно. */",
     "final class Data {",
     "    record Entry(int cat, String id, int accent, String icon, int a, int b, String[] chain) { }", "",
     "    static final List<Entry> ALL = List.of("]
lines = []
for (cat, eid, acc, icon, a, b, chain) in rows:
    ch = ", ".join('"%s"' % c for c in chain)
    lines.append('        new Entry(%d, "%s", 0x%06X, "%s", %d, %d, new String[] {%s})' % (cat, eid, acc, icon, a, b, ch))
j.append(",\n".join(lines))
j += ["    );", "",
      "    static List<Entry> of(int cat) {",
      "        List<Entry> out = new ArrayList<>();",
      "        for (Entry e : ALL) {", "            if (e.cat() == cat) {", "                out.add(e);", "            }", "        }",
      "        return out;", "    }", "}", ""]
open(JAVA, "w", encoding="utf-8").write("\n".join(j))
print("entries:", len(rows), "lang keys:", len(lang))
