#!/usr/bin/env bash
# tools/prova-colori-3d.sh — la copia 3D della tasca non ha blocchi bianchi.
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
print(sum(bianco(q.get('material')) for me in g['meshes'] for q in me['primitives']))
EOF
blender -b --python "$T/scena.py" -- "$T/scena.blend" >/dev/null 2>&1
blender -b "$T/scena.blend" --python-expr "import bpy; bpy.ops.export_scene.gltf(filepath='$T/prima.glb', export_format='GLB')" >/dev/null 2>&1
blender -b "$T/scena.blend" --python pc/src/main/resources/colori-3d.py -- "$T/dopo.glb" >/dev/null 2>&1
P=$(python3 "$T/conta.py" "$T/prima.glb"); D=$(python3 "$T/conta.py" "$T/dopo.glb")
echo "colori-3d: superfici bianche su 6 casi — export nudo $P, colori-3d.py $D"
[ "$P" -ge 3 ] || { echo "ROSSO: l'export nudo non mostra il difetto: la prova non prova"; exit 1; }
[ "$D" -eq 0 ] || { echo "ROSSO: restano superfici bianche"; exit 1; }
echo "colori-3d: VERDE"
