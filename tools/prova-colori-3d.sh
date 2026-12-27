#!/usr/bin/env bash
# tools/prova-colori-3d.sh — la copia 3D della tasca non ha blocchi bianchi (#tv18).
# Una scena finta con ogni caso che usciva bianco (Color Ramp, Mix di Emission, Glass, immagine persa, senza materiale, ologramma Transparent+Emission):
# l'export nudo di prima DEVE mostrarne (sennò la prova non prova niente), colori-3d.py nessuno. Exit != 0 se no.
set -euo pipefail
cd "$(dirname "$0")/.."
T=$(mktemp -d "${TMPDIR:-/tmp}/colori3d.XXXXXX"); trap 'rm -rf "$T"' EXIT
cat > "$T/scena.py" <<'EOF'
import bpy, sys
bpy.ops.wm.read_factory_settings(use_empty=True)
def cubo(x, m=None):
    bpy.ops.mesh.primitive_cube_add(location=(x, 0, 0))
    if m: bpy.context.object.data.materials.append(m)
def mat(nome):
    m = bpy.data.materials.new(nome); m.use_nodes = True; return m, m.node_tree
m, nt = mat('rampa'); r = nt.nodes.new('ShaderNodeValToRGB'); nt.links.new(r.outputs[0], nt.nodes['Principled BSDF'].inputs['Base Color']); cubo(0, m)
m, nt = mat('mix'); o = nt.nodes['Material Output']; mx = nt.nodes.new('ShaderNodeMixShader')
a = nt.nodes.new('ShaderNodeEmission'); a.inputs['Color'].default_value = (0, 0, 0, 1)
b = nt.nodes.new('ShaderNodeEmission'); b.inputs['Color'].default_value = (1, 1, 1, 1)
nt.links.new(a.outputs[0], mx.inputs[1]); nt.links.new(b.outputs[0], mx.inputs[2]); nt.links.new(mx.outputs[0], o.inputs['Surface']); cubo(3, m)
m, nt = mat('vetro'); g = nt.nodes.new('ShaderNodeBsdfGlass'); nt.links.new(g.outputs[0], nt.nodes['Material Output'].inputs['Surface']); cubo(6, m)
m, nt = mat('persa'); i = nt.nodes.new('ShaderNodeTexImage'); i.image = bpy.data.images.new('persa', 4, 4); i.image.source = 'FILE'; i.image.filepath = '//non/esiste.png'
nt.links.new(i.outputs[0], nt.nodes['Principled BSDF'].inputs['Base Color']); cubo(9, m)
cubo(12)
m, nt = mat('ologramma'); o = nt.nodes['Material Output']; mx = nt.nodes.new('ShaderNodeMixShader'); lw = nt.nodes.new('ShaderNodeLayerWeight')
tr = nt.nodes.new('ShaderNodeBsdfTransparent'); em = nt.nodes.new('ShaderNodeEmission'); em.inputs['Color'].default_value = (0.4, 1, 1, 1)
nt.links.new(lw.outputs['Facing'], mx.inputs[0]); nt.links.new(tr.outputs[0], mx.inputs[1]); nt.links.new(em.outputs[0], mx.inputs[2])
nt.links.new(mx.outputs[0], o.inputs['Surface']); cubo(15, m)
# un muro nero solo di fronte esatto (Layer Weight a 1 → rampa → Mix di Emission nero/bianco): in Blender è chiaro (#n8h6, «The 151 Studio V6»)
m, nt = mat('muro'); o = nt.nodes['Material Output']; mx = nt.nodes.new('ShaderNodeMixShader'); lw = nt.nodes.new('ShaderNodeLayerWeight'); lw.inputs['Blend'].default_value = 1.0
r = nt.nodes.new('ShaderNodeValToRGB'); r.color_ramp.elements[1].position = 0.95
a = nt.nodes.new('ShaderNodeEmission'); a.inputs['Color'].default_value = (0, 0, 0, 1)
b = nt.nodes.new('ShaderNodeEmission'); b.inputs['Color'].default_value = (0.8, 0.9, 1, 1)
nt.links.new(lw.outputs['Facing'], r.inputs[0]); nt.links.new(r.outputs[0], mx.inputs[0]); nt.links.new(a.outputs[0], mx.inputs[1]); nt.links.new(b.outputs[0], mx.inputs[2])
nt.links.new(mx.outputs[0], o.inputs['Surface']); cubo(18, m)
# un terreno che cambia colore con l'altezza (Texture Coordinate → Separate XYZ → rampa): ogni vertice il suo colore (#n8h6, «Dino!»)
m, nt = mat('terreno'); tc = nt.nodes.new('ShaderNodeTexCoord'); sx = nt.nodes.new('ShaderNodeSeparateXYZ'); r = nt.nodes.new('ShaderNodeValToRGB')
r.color_ramp.elements[0].color = (0.5, 0.2, 0, 1); r.color_ramp.elements[1].color = (0, 0, 1, 1)
nt.links.new(tc.outputs['Generated'], sx.inputs[0]); nt.links.new(sx.outputs['Z'], r.inputs[0]); nt.links.new(r.outputs[0], nt.nodes['Principled BSDF'].inputs['Base Color']); cubo(21, m)
bpy.ops.wm.save_as_mainfile(filepath=sys.argv[sys.argv.index('--') + 1])
EOF
cat > "$T/conta.py" <<'EOF'
import json, struct, sys
b = open(sys.argv[1], 'rb').read(); n = struct.unpack('<I', b[12:16])[0]; g = json.loads(b[20:20 + n]); ms = g.get('materials', [])
def bianco(i):
    if i is None: return True
    m = ms[i]; p = m.get('pbrMetallicRoughness', {})
    if m.get('alphaMode') == 'BLEND': return False
    if 'baseColorTexture' in p or 'emissiveTexture' in m: return False
    return p.get('baseColorFactor', [1, 1, 1, 1])[:3] == [1, 1, 1] or m.get('emissiveFactor', [0, 0, 0]) == [1, 1, 1]
print(sum(bianco(q.get('material')) and 'COLOR_0' not in q['attributes'] for me in g['meshes'] for q in me['primitives']))   # coi colori ai vertici il fattore bianco è giusto
def di(nome): return next(i for i, m in enumerate(ms) if m.get('name') == nome)
muro = ms[di('muro')].get('pbrMetallicRoughness', {}).get('baseColorFactor', [1, 1, 1, 1])
terreno = [q for me in g['meshes'] for q in me['primitives'] if q.get('material') == di('terreno')]
print(int(sum(muro[:3]) / 3 < 0.5), int(not all('COLOR_0' in q['attributes'] for q in terreno)))
EOF
blender -b --python "$T/scena.py" -- "$T/scena.blend" >/dev/null 2>&1
blender -b "$T/scena.blend" --python-expr "import bpy; bpy.ops.export_scene.gltf(filepath='$T/prima.glb', export_format='GLB')" >/dev/null 2>&1
blender -b --python pc/src/main/resources/colori-3d.py -- "$T/scena.blend" "$T/dopo.glb" >/dev/null 2>&1
{ read -r P; read -r PV; } < <(python3 "$T/conta.py" "$T/prima.glb"); { read -r D; read -r DV; } < <(python3 "$T/conta.py" "$T/dopo.glb")
echo "colori-3d: superfici bianche su 8 casi — export nudo $P, colori-3d.py $D · muro scuro e terreno senza colori ai vertici (1 = sì): nudo $PV, colori-3d.py $DV"
[ "$P" -ge 3 ] || { echo "ROSSO: l'export nudo non mostra il difetto: la prova non prova"; exit 1; }
[ "$D" -eq 0 ] || { echo "ROSSO: restano superfici bianche"; exit 1; }
[ "$DV" = "0 0" ] || { echo "ROSSO: il muro esce scuro o il terreno perde il colore punto per punto ($DV)"; exit 1; }
# una scena senza superfici (uno schizzo a matita): nessuna copia, mai un .glb vuoto che il telefono non sa aprire (#n8h6)
blender -b --python-expr "import bpy; bpy.ops.wm.read_factory_settings(use_empty=True); bpy.ops.object.empty_add(); bpy.ops.wm.save_as_mainfile(filepath='$T/vuota.blend')" >/dev/null 2>&1
blender -b --python pc/src/main/resources/colori-3d.py -- "$T/vuota.blend" "$T/vuota.glb" >/dev/null 2>&1 && V=0 || V=$?
[ "$V" -ne 0 ] && [ ! -e "$T/vuota.glb" ] || { echo "ROSSO: una scena vuota lascia una copia vuota (exit $V)"; exit 1; }
echo "colori-3d: scena senza superfici → nessuna copia (exit $V)"
# un punto solo moltiplicato da tre Array, a cui un cubo si appoggia (la griglia di «The 151 Studio V6»): aperto intero chiede GB di RAM,
# oltre il tetto della tasca → nessuna copia. apri-3d.py la spegne prima di aprire: copia fatta, con una frazione della memoria (#n8h6)
blender -b --python-expr "
import bpy
bpy.ops.wm.read_factory_settings(use_empty=True)
me = bpy.data.meshes.new('punto'); me.from_pydata([(0, 0, 0)], [], []); g = bpy.data.objects.new('GRIGLIA', me); bpy.context.scene.collection.objects.link(g)
for i in range(3):
    m = g.modifiers.new('a%d' % i, 'ARRAY'); m.count = 300; m.use_relative_offset = False; m.use_constant_offset = True; m.constant_offset_displace = [0.01 if k == i else 0 for k in range(3)]
bpy.ops.mesh.primitive_cube_add(); c = bpy.context.object; c.modifiers.new('s', 'SHRINKWRAP').target = g
bpy.ops.wm.save_as_mainfile(filepath='$T/griglia.blend')" >/dev/null 2>&1
picco() { python3 -c "
import resource, subprocess, sys
r = subprocess.run(sys.argv[1:], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
print(r.returncode, resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss // 1024)" "$@"; }
read -r _ INTERO < <(picco blender -b "$T/griglia.blend" --python-expr "pass")
read -r GE LEGGERO < <(picco blender -b --python pc/src/main/resources/colori-3d.py -- "$T/griglia.blend" "$T/griglia.glb")
GM=$(python3 -c "
import json, struct, sys
f = open(sys.argv[1], 'rb'); f.seek(12); n = struct.unpack('<I', f.read(4))[0]; f.seek(20); print(len(json.loads(f.read(n)).get('meshes', [])))" "$T/griglia.glb" 2>/dev/null || echo 0)
echo "colori-3d: griglia di punti — aperta intera $INTERO MB, con apri-3d.py $LEGGERO MB (exit $GE, superfici $GM)"
[ "$INTERO" -ge $((LEGGERO * 2)) ] || { echo "ROSSO: la griglia intera non pesa il doppio: la prova non prova"; exit 1; }
[ "$GE" -eq 0 ] && [ "$GM" -eq 1 ] && [ "$LEGGERO" -lt 900 ] || { echo "ROSSO: la griglia di punti non dà una copia leggera"; exit 1; }
# un'animazione salvata sull'ultimo fotogramma, dove il cubo è già uscito di scena (dietro la camera): l'anteprima usciva vuota.
# anteprima-3d.py riprova a metà animazione: almeno l'1% dell'immagine si vede; il fotogramma salvato da solo DEVE essere vuoto (#n8h6)
blender -b --python-expr "
import bpy
bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene; sc.frame_start = 1; sc.frame_end = 21
bpy.ops.object.camera_add(location=(0, -10, 0), rotation=(1.5708, 0, 0)); sc.camera = bpy.context.object
bpy.ops.object.light_add(type='SUN'); bpy.ops.mesh.primitive_cube_add(); c = bpy.context.object
for f, y in ((1, 0), (11, 0), (21, -60)):
    c.location = (0, y, 0); c.keyframe_insert('location', frame=f)
sc.frame_set(21); bpy.ops.wm.save_as_mainfile(filepath='$T/uscito.blend')" >/dev/null 2>&1
alfa() { magick "$1" -format '%[fx:int(1000*mean.a)]' info: 2>/dev/null || echo -1; }
blender -b "$T/uscito.blend" --python-expr "import bpy; s = bpy.context.scene; s.render.film_transparent = True; s.render.resolution_x = 320; s.render.resolution_y = 200; s.render.image_settings.file_format = 'PNG'; s.render.image_settings.color_mode = 'RGBA'; s.render.filepath = '$T/salvato.png'; bpy.ops.render.render(write_still=True)" >/dev/null 2>&1
blender -b --python pc/src/main/resources/anteprima-3d.py -- "$T/uscito.blend" "$T/anteprima.png" >/dev/null 2>&1 || true
AS=$(alfa "$T/salvato.png"); AA=$(alfa "$T/anteprima.png")
echo "anteprima-3d: animazione ferma a scena vuota — si vede (millesimi dell'immagine): fotogramma salvato $AS, anteprima $AA"
[ "$AS" -ge 0 ] && [ "$AS" -lt 10 ] || { echo "ROSSO: il fotogramma salvato non è vuoto: la prova non prova"; exit 1; }
[ "$AA" -ge 10 ] || { echo "ROSSO: l'anteprima di un'animazione ferma fuori campo resta vuota"; exit 1; }
echo "colori-3d: VERDE"
