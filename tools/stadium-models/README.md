# Modèles 3D des stades

Modèles légers des stades au format glTF binaire (`.glb`), générés par du code, puis finis dans Blender.

| Fichier                                                             | Triangles | Poids  | Avec gzip |
| ------------------------------------------------------------------- | --------- | ------ | --------- |
| `models/anfield.glb` : modèle de base                               | 19 592    | 332 ko | 151 ko    |
| `models/anfield-refined.glb` : arêtes chanfreinées et ombres douces | 27 362    | 587 ko | 288 ko    |
| `images/anfield.webp` : image de synthèse, 1600 × 900               |           | 190 ko |           |

## Commandes

```bash
node build.mjs          # 1. régénère les modèles de base (Node seul)
node refine.mjs         # 2. produit les modèles finis (Blender)
node surroundings.mjs   # 3. télécharge le quartier depuis OpenStreetMap (rarement utile)
blender -b -P blender/render.py -- models/anfield-refined.glb stadiums/anfield-surroundings.json images/anfield.webp
node --test             # vérifie les modèles
```

Blender 5.3 s'installe avec `brew install --cask blender`. Il ne sert qu'à régénérer les fichiers, pas à les afficher ni
à lancer les tests. D'une génération à l'autre, `refine.mjs` donne un modèle équivalent mais pas identique à l'octet près :
ne versionner le fichier que si le modèle de base ou la finition a changé.

## Conventions

- 1 unité = 1 mètre, axe Y vers le haut, centre du terrain à l'origine, grand côté du terrain sur l'axe X.
- Chaque tribune est un nœud nommé, à cibler avec `getObjectByName` : pour Anfield, `MainStand` (-Z), `Kop` (-X),
  `SirKennyDalglishStand` (+Z), `AnfieldRoadStand` (+X), plus `Pitch` et `Ground` (socle, masquable).
- Les matériaux sont nommés (`seat`, `roof`, `brick`…), donc recolorables à l'exécution. Aucune texture.
- Les fichiers utilisent l'extension `KHR_mesh_quantization`, lue nativement par three.js. Ils ne contiennent pas de
  normales : le lecteur calcule un rendu à facettes. Pour les ombres portées, régler `shadow.bias`, car `normalBias` est
  sans effet.
- Le modèle fini porte ses ombres douces dans les couleurs de sommets (`COLOR_0`) : il garde du relief même sans ombres
  portées, ce qui allège l'affichage sur téléphone.

## Ajouter un stade

Créer `stadiums/<stade>.mjs` sur le modèle d'`anfield.mjs` (exports `id`, `palette`, `build`), puis l'ajouter à la liste
`stadiums` de `build.mjs`. Les briques communes sont dans `lib/` : gradins, charpentes, pylônes, murs, terrain. Pour
l'image, le point de vue et l'emprise du site se règlent en tête de `blender/render.py`.

## Sources et fidélité

- Emprises au sol et quartier : © contributeurs OpenStreetMap, licence ODbL. **Cette mention doit figurer dans
  l'application, y compris à côté de l'image.**
- Hauteurs publiées : pylônes de la Main Stand (28 m), Anfield Road Stand (39 m). Les autres hauteurs, le nombre de rangs
  et les façades sont estimés d'après des photographies : le modèle illustre le stade, il ne sert pas à le mesurer.
- Sur l'image, la hauteur des maisons, les fenêtres, les voitures et une partie des arbres sont inventées.
- Ni blason ni logo de sponsor : seules les initiales « L.F.C. » figurent dans les sièges du Kop.
