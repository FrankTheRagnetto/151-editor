# L'anteprima di un .blend per la tasca e la porta (#vw18): Blender la disegna (EEVEE, come il render dell'autore),
# nella misura in cui la scheda la mostra; la miniatura salvata nel file è 128 px e sul telefono si vedeva sfocata.
# Camera della scena se c'è (l'inquadratura dell'autore), altrimenti una camera che inquadra tutti gli oggetti visibili.
import bpy, os, sys, math
from mathutils import Vector

ARG = sys.argv[sys.argv.index("--") + 1:]   # <file.blend> <uscita.png>; il file lo apre apri-3d.py, accanto a questo
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "apri-3d.py")).read())
apri(ARG[0])
out = ARG[1]
LARGO, ALTO = 640, 400
POCO = 0.01   # sotto questa parte visibile l'inquadratura dell'autore non mostra niente
sc = bpy.context.scene
motori = [m.identifier for m in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items]
sc.render.engine = "BLENDER_EEVEE" if "BLENDER_EEVEE" in motori else "BLENDER_EEVEE_NEXT"
if hasattr(sc, "eevee"): sc.eevee.taa_render_samples = 16
sc.render.film_transparent = True
if hasattr(sc.render.image_settings, "media_type"): sc.render.image_settings.media_type = "IMAGE"
sc.render.image_settings.file_format = "PNG"; sc.render.image_settings.color_mode = "RGBA"
sc.render.use_stamp = False

# immagini perse (file spostati, vecchi PC): Blender le dipinge magenta. Prima si cercano accanto al progetto, poi
# quelle che mancano ancora si staccano e la presa prende il grigio: la stessa regola della copia 3D (colori-3d.py, GRIGIO)
cartella = os.path.dirname(os.path.abspath(ARG[0]))
if cartella:
    try: bpy.ops.file.find_missing_files(directory=cartella)
    except Exception as e: print("anteprima-3d: find_missing_files", e)
for m in list(bpy.data.materials) + list(bpy.data.worlds):   # anche il cielo: un'immagine persa lì tinge di magenta tutta la luce
    if not (m.use_nodes and m.node_tree): continue
    nt = m.node_tree
    for n in nt.nodes:
        if n.type in ("TEX_IMAGE", "TEX_ENVIRONMENT") and (n.image is None or n.image.size[0] == 0):
            for l in [l for o in n.outputs for l in o.links]:
                presa = l.to_socket; nt.links.remove(l)
                if presa.type == "RGBA": presa.default_value = (0.5, 0.5, 0.5, 1.0)

def tutto_in_vista():
    """Una camera nostra che inquadra tutti gli oggetti visibili; falso se non c'è niente da inquadrare."""
    tipi = {"MESH", "CURVE", "SURFACE", "META", "FONT", "GPENCIL", "GREASEPENCIL", "VOLUME", "POINTCLOUD", "CURVES"}
    punti = [o.matrix_world @ Vector(c) for o in sc.objects if o.type in tipi and o.visible_get() for c in o.bound_box]
    if not punti:
        return False
    lo = Vector((min(p.x for p in punti), min(p.y for p in punti), min(p.z for p in punti)))
    hi = Vector((max(p.x for p in punti), max(p.y for p in punti), max(p.z for p in punti)))
    centro, raggio = (lo + hi) / 2, max((hi - lo).length / 2, 1e-3)
    dati = bpy.data.cameras.new("anteprima"); dati.lens = 50
    cam = bpy.data.objects.new("anteprima", dati); sc.collection.objects.link(cam)
    sc.render.resolution_x, sc.render.resolution_y = LARGO, ALTO
    sc.render.pixel_aspect_x = sc.render.pixel_aspect_y = 1
    fov = min(dati.angle_x, 2 * math.atan(math.tan(dati.angle_x / 2) * ALTO / LARGO))
    verso = Vector((1.0, -1.2, 0.8)).normalized()
    dist = raggio / math.sin(fov / 2) * 1.05
    cam.location = centro + verso * dist
    cam.rotation_euler = (-verso).to_track_quat("-Z", "Y").to_euler()
    dati.clip_start = dist / 1000; dati.clip_end = dist * 4
    sc.camera = cam
    return True


def quanto_si_vede(png):
    """La parte dell'immagine che non è trasparente (0..1)."""
    im = bpy.data.images.load(png, check_existing=False)
    try:
        alfa = list(im.pixels)[3::4]
        return sum(1 for a in alfa if a > 0.02) / max(1, len(alfa))
    finally:
        bpy.data.images.remove(im)


autore = sc.camera is not None and sc.camera.type == "CAMERA"
if autore:
    rx, ry = sc.render.resolution_x * sc.render.pixel_aspect_x, sc.render.resolution_y * sc.render.pixel_aspect_y
    k = min(LARGO / rx, ALTO / ry)
    sc.render.resolution_x, sc.render.resolution_y = max(1, round(rx * k)), max(1, round(ry * k))
elif not tutto_in_vista():
    sys.exit(3)
sc.render.resolution_percentage = 100
sc.render.filepath = out
bpy.ops.render.render(write_still=True)
# la scheda usciva vuota quando il fotogramma salvato non mostra niente (un'animazione ferma alla fine, fuori campo) o la camera
# dell'autore non guarda gli oggetti. Meno dell'1% dell'immagine = si riprova, al massimo tre volte: a metà dell'animazione, al
# suo inizio, poi con la camera nostra che inquadra tutto (#n8h6)
def vuota():
    return quanto_si_vede(out) < POCO


if vuota():
    salvato = sc.frame_current
    for f in dict.fromkeys(((sc.frame_start + sc.frame_end) // 2, sc.frame_start)):
        if f == salvato: continue
        sc.frame_set(f); bpy.ops.render.render(write_still=True)
        if not vuota(): break
    else:
        sc.frame_set(salvato)
        if autore and tutto_in_vista():
            bpy.ops.render.render(write_still=True)
