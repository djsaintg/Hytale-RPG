"""Gives cloth and leather armour a real bench (Hytale 0.8.3 ships their recipes on a placeholder bench "TODO").

Cloth armour -> the Loom (vanilla's own ingredients: cloth bolts, logs, a little metal).
Leather armour -> the Tannery, a 2-slot processing bench: leather of the set's own kind + one ingredient that tells
the pieces apart (the bench picks its recipe from what's in the slots, so no two recipes may share inputs).
Writes full copies of the vanilla item files with only "Recipe" replaced (same ids = our pack overrides them).
Re-run after a Hytale update:  python3 -I tools/make_armor_recipes.py <Assets.zip> src/main/resources
"""
import json, os, sys, zipfile
assets, res = sys.argv[1], sys.argv[2]
z = zipfile.ZipFile(assets)
names = z.namelist()
CLOTH = ["Wool", "Linen", "Cotton", "Silk", "Cindercloth"]
LEATHER = {"Soft": ("Ingredient_Leather_Soft", 1), "Light": ("Ingredient_Leather_Light", 1),
           "Medium": ("Ingredient_Leather_Medium", 1), "Heavy": ("Ingredient_Leather_Heavy", 2),
           "Raven": ("Ingredient_Leather_Dark", 2)}
PIECES = {"Chest": (6, {"ResourceTypeId": "Wood_Trunk", "Quantity": 2}),
          "Legs": (4, {"ItemId": "Ingredient_Bolt_Wool", "Quantity": 2}),
          "Head": (3, {"ItemId": "Ingredient_Fibre", "Quantity": 4}),
          "Hands": (2, {"ItemId": "Ingredient_Stick", "Quantity": 2})}
written = 0
def emit(path, item):
    global written
    out = os.path.join(res, path)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    json.dump(item, open(out, "w"), indent=2)
    written += 1
for name in names:
    if not name.startswith("Server/Item/Items/Armor/") or not name.endswith(".json"):
        continue
    iid = os.path.basename(name)[:-5]
    parts = iid.split("_")   # Armor_Cloth_Wool_Chest / Armor_Leather_Light_Chest
    if len(parts) != 4 or parts[0] != "Armor" or parts[3] not in PIECES:
        continue
    item = json.loads(z.read(name))
    recipe = item.get("Recipe")
    if not recipe:
        continue
    if parts[1] == "Cloth" and parts[2] in CLOTH:
        recipe["BenchRequirement"] = [{"Type": "Crafting", "Id": "Loombench"}]
    elif parts[1] == "Leather" and parts[2] in LEATHER:
        leather, tier = LEATHER[parts[2]]
        n, extra = PIECES[parts[3]]
        bench = {"Type": "Processing", "Id": "Tannery"}
        if tier > 1:
            bench["RequiredTierLevel"] = tier
        recipe = {"Input": [{"ItemId": leather, "Quantity": n}, extra], "BenchRequirement": [bench],
                  "OutputQuantity": 1, "TimeSeconds": 8}
    else:
        continue
    item["Recipe"] = recipe
    emit(name, item)
print("armour recipes written:", written)
