# La copia 3D della tasca: prima dell'export glTF, ogni superficie prende il colore che ha in Blender.
# L'export glTF capisce solo Principled/Emission con un colore fisso o un'immagine diretta: tutto il resto
# (Color Ramp, Mix, Glass, Diffuse, immagine che non si trova) usciva BIANCO pieno sul telefono.
# Si cambia solo la copia in memoria: il .blend non viene mai salvato.
#   blender -b <file.blend> --python colori-3d.py -- <uscita.glb>
import bpy, os, sys

GRIGIO = (0.5, 0.5, 0.5, 1.0)          # immagine persa / nodo che non ha un colore: grigio, mai bianco pieno
VETRO_ALFA = 0.25


def immagine_viva(n):
    return n.type == 'TEX_IMAGE' and n.image is not None and n.image.size[0] > 0


def a_monte(n, visti=None):
    """Il primo nodo immagine leggibile risalendo dal nodo n (Mix, Hue, Gamma… davanti a un'immagine)."""
    visti = visti or set()
    if n in visti: return None
    visti.add(n)
    if immagine_viva(n): return n
    for i in n.inputs:
        if i.is_linked:
            t = a_monte(i.links[0].from_node, visti)
            if t: return t
    return None


def colore_di(n, visti=None):
    """Un colore che rappresenta il nodo: Color Ramp = media delle sue tappe, RGB = il suo, il resto = il primo colore che porta."""
    visti = visti or set()
    if n in visti: return GRIGIO
    visti.add(n)
    if n.type == 'VALTORGB':
        e = n.color_ramp.elements
        return tuple(sum(x.color[k] for x in e) / len(e) for k in range(3)) + (1.0,)
    if n.type == 'RGB': return tuple(n.outputs[0].default_value)
    if n.type == 'TEX_IMAGE': return GRIGIO
    for i in n.inputs:
        if i.type == 'RGBA':
            return colore_di(i.links[0].from_node, visti) if i.is_linked else tuple(i.default_value)
    return GRIGIO


def sistema_colore(nt, presa):
    """Una presa colore che l'export non capirebbe diventa un'immagine diretta o un colore fisso."""
    if not presa.is_linked: return
    da = presa.links[0].from_node
    if immagine_viva(da): return
    img = a_monte(da)
    if img:
        nt.links.new(img.outputs['Color'], presa)
    else:
        c = colore_di(da)
        for l in list(presa.links): nt.links.remove(l)
        presa.default_value = c


def colore_presa(i):
    return colore_di(i.links[0].from_node) if i.is_linked else tuple(i.default_value)


def fattore(i):
    """Il peso di un Mix. Layer Weight/Fresnel (contorni, effetto cartone) dipendono dalla vista: si prende la faccia di fronte."""
    if not i.is_linked: return i.default_value
    n = i.links[0].from_node
    if n.type in ('LAYER_WEIGHT', 'FRESNEL'): return 0.0
    if n.type == 'VALTORGB' and n.inputs[0].is_linked and n.inputs[0].links[0].from_node.type in ('LAYER_WEIGHT', 'FRESNEL'):
        return sum(n.color_ramp.evaluate(0.0)[:3]) / 3
    return sum(colore_di(n)[:3]) / 3


def riassunto(n):
    """(colore, emette, vetro) di un albero di shader: Mix = le due metà pesate dal fattore (Color Ramp = la sua media)."""
    if n is None: return ((0.0, 0.0, 0.0, 1.0), False, False)
    if n.type in ('MIX_SHADER', 'ADD_SHADER'):
        sh = [i.links[0].from_node if i.is_linked else None for i in n.inputs if i.type == 'SHADER']
        a, b = riassunto(sh[0]), riassunto(sh[1])
        # metà Transparent (ologrammi, vetri finti): si vede attraverso, col colore dell'altra metà
        if a[0] is None or b[0] is None:
            o = b if a[0] is None else a
            return (o[0] or GRIGIO, o[1], True)
        if n.type == 'MIX_SHADER':
            f = fattore(n.inputs[0])
        c = tuple((a[0][k] * (1 - f) + b[0][k] * f) if n.type == 'MIX_SHADER' else min(1.0, a[0][k] + b[0][k]) for k in range(3)) + (1.0,)
        return (c, a[1] or b[1], a[2] and b[2])
    if n.type == 'BSDF_TRANSPARENT': return (None, False, True)
    if n.type == 'BSDF_PRINCIPLED': return (colore_presa(n.inputs['Base Color']), False, False)
    col = n.inputs.get('Color')
    return (colore_presa(col) if col is not None else GRIGIO, n.type == 'EMISSION', n.type == 'BSDF_GLASS')


def trasparente(m):
    if hasattr(m, 'surface_render_method'): m.surface_render_method = 'BLENDED'
    if hasattr(m, 'blend_method'): m.blend_method = 'BLEND'


def sistema(m):
    if not m.use_nodes or not m.node_tree: return
    nt = m.node_tree
    out = next((n for n in nt.nodes if n.type == 'OUTPUT_MATERIAL' and n.is_active_output), None) \
        or next((n for n in nt.nodes if n.type == 'OUTPUT_MATERIAL'), None)
    if out is None or not out.inputs['Surface'].is_linked: return
    s = out.inputs['Surface'].links[0].from_node
    if s.type == 'BSDF_PRINCIPLED':
        sistema_colore(nt, s.inputs['Base Color'])
        t = s.inputs.get('Transmission Weight') or s.inputs.get('Transmission')
        if t is not None and not t.is_linked and t.default_value > 0.5:   # vetro: trasparente, non la rifrazione (costa sul telefono)
            t.default_value = 0.0; s.inputs['Alpha'].default_value = VETRO_ALFA; trasparente(m)
        return
    # Emission, Glass, Diffuse, Mix…: un Principled solo, col colore che si vede in Blender;
    # chi emette diventa Background = «unlit» nel glTF: il colore resta quello, la luce del telefono non lo sbianca
    c, emette, vetro = riassunto(s)
    c = c or GRIGIO
    emette = emette and not vetro   # unlit non sa essere trasparente: il trasparente vince
    img = a_monte(s)
    if emette:
        p = nt.nodes.new('ShaderNodeBackground'); presa = p.inputs['Color']
    else:
        p = nt.nodes.new('ShaderNodeBsdfPrincipled'); presa = p.inputs['Base Color']
        p.inputs['Emission Color'].default_value = (0.0, 0.0, 0.0, 1.0)
    if img: nt.links.new(img.outputs['Color'], presa)
    else: presa.default_value = c
    for l in list(out.inputs['Volume'].links): nt.links.remove(l)   # un volume legato allo shader: l'export lo legge come luce
    if vetro and not emette: p.inputs['Alpha'].default_value = VETRO_ALFA; trasparente(m)
    nt.links.new(p.outputs[0], out.inputs['Surface'])


cartella = os.path.dirname(bpy.data.filepath)
if cartella:
    try: bpy.ops.file.find_missing_files(directory=cartella)   # immagini spostate accanto al progetto
    except Exception as e: print('colori-3d: find_missing_files', e)
for m in bpy.data.materials:
    if m.users: sistema(m)

grigio = None
for o in bpy.data.objects:   # senza materiale = bianco pieno nel glTF; in Blender è grigio
    if o.type == 'MESH' and not any(s.material for s in o.material_slots):
        if grigio is None:
            grigio = bpy.data.materials.new('151 grigio'); grigio.use_nodes = True
            grigio.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = GRIGIO
        if o.material_slots:
            for s in o.material_slots: s.material = grigio
        else: o.data.materials.append(grigio)

uscita = sys.argv[sys.argv.index('--') + 1]
bpy.ops.export_scene.gltf(filepath=uscita, export_format='GLB', export_animations=True, export_apply=True)
