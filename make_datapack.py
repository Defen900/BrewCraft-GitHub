"""
BrewCraft — генератор датапака с достижениями («журнал дегустаций» в окне достижений Minecraft).

Запуск:  python3 make_datapack.py   ->  BrewCraft-Advancements.zip
Нужен PyYAML (pip install pyyaml). Положите zip в <папка мира>/datapacks/ и перезапустите сервер.
Достижение на каждый алкогольный напиток из drinks.yml + корневая вкладка + «Сомелье».
Выдаёт их плагин (критерий "tasted", триггер impossible) при первой пробе напитка.
"""
import json, re, zipfile, yaml

NS = "brewcraft"
drinks = yaml.safe_load(open("src/main/resources/drinks.yml", encoding="utf-8"))["drinks"]

def plain(s): return re.sub(r"&[0-9a-fk-or]", "", s)
def icon(model): return {"id": "minecraft:honey_bottle", "components": {"minecraft:item_model": f"{NS}:{model}"}}
CRIT = {"tasted": {"trigger": "minecraft:impossible"}}

files = {}
files["pack.mcmeta"] = json.dumps({"pack": {"description": "BrewCraft: достижения (журнал дегустаций)",
                                            "min_format": [119, 0], "max_format": [119, 99]}}, ensure_ascii=False, indent=2)
files[f"data/{NS}/advancement/root.json"] = json.dumps({
    "display": {"icon": {"id": "minecraft:barrel", "components": {"minecraft:item_model": f"{NS}:ferment_barrel"}},
                "title": {"text": "BrewCraft"}, "description": {"text": "Попробуйте все напитки"},
                "show_toast": False, "announce_to_chat": False},
    "criteria": {"tasted": {"trigger": "minecraft:tick"}}}, ensure_ascii=False, indent=2)

n = 0
for did, d in drinks.items():
    if not d.get("drinkable", True) or d.get("sober", 0) > 0 or d.get("abv", 5) <= 0:
        continue
    n += 1
    files[f"data/{NS}/advancement/tasting/{did}.json"] = json.dumps({
        "parent": f"{NS}:root",
        "display": {"icon": icon(d.get("model", did)), "title": {"text": plain(d["name"])},
                    "description": {"text": f"Попробуйте: {plain(d['name'])} ({d.get('abv', 5)}%)"},
                    "frame": "task", "show_toast": True, "announce_to_chat": False},
        "criteria": CRIT}, ensure_ascii=False, indent=2)

files[f"data/{NS}/advancement/tasting/sommelier.json"] = json.dumps({
    "parent": f"{NS}:root",
    "display": {"icon": icon("cognac"), "title": {"text": "Сомелье"},
                "description": {"text": "Попробуйте ВСЕ алкогольные напитки"},
                "frame": "challenge", "show_toast": True, "announce_to_chat": True},
    "criteria": CRIT}, ensure_ascii=False, indent=2)

with zipfile.ZipFile("BrewCraft-Advancements.zip", "w", zipfile.ZIP_DEFLATED) as z:
    for k, v in files.items(): z.writestr(k, v)
print("достижений напитков:", n, "+ сомелье")
