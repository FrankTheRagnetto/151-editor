# Apre un .blend per la copia 3D e per l'anteprima (colori-3d.py, anteprima-3d.py lo eseguono: una casa sola).
# Blender, aprendo, calcola tutti i modificatori. Una mesh SENZA facce moltiplicata da Array non si vede e non si esporta,
# ma si calcola lo stesso: la griglia di punti di «The 151 Studio V6» (1 vertice × 3 Array) chiedeva 4,5 GB solo per aprire,
# oltre il tetto di RAM della tasca → mai una copia per il telefono (#n8h6). Qui si guarda dentro PRIMA di aprire:
# niente del genere → si apre come sempre; altrimenti si prende la scena con quei modificatori spenti (470 MB).
# Chi si appoggiava a quei punti (Shrinkwrap sulla griglia: i vertici «a scatti») resta com'è senza lo scatto:
# una differenza piccola contro nessuna copia.
import bpy

NON_FANNO_FACCE = ('ARRAY', 'MIRROR')


def apri(file):
    bpy.ops.wm.read_homefile(use_empty=True)   # niente cubo d'avvio: i nomi del progetto restano i suoi
    prima = list(bpy.data.scenes)
    for s in prima: s.name = '151 avvio'
    with bpy.data.libraries.load(file) as (da, a): a.scenes = list(da.scenes)
    def inutile(o):
        return o.type == 'MESH' and len(o.data.polygons) == 0 and len(o.modifiers) > 0 and all(
            m.type in NON_FANNO_FACCE and getattr(m, 'start_cap', None) is None and getattr(m, 'end_cap', None) is None for m in o.modifiers)
    pesanti = [o for o in bpy.data.objects if inutile(o)]
    # più scene: quale fosse aperta lo sa solo il file intero → come sempre
    if not pesanti or len(a.scenes) != 1:
        bpy.ops.wm.open_mainfile(filepath=file)
        return
    for o in pesanti:
        print('apri-3d: senza facce, modificatori spenti:', o.name)
        for m in o.modifiers: m.show_viewport = False; m.show_render = False
    for o in bpy.data.objects:   # appoggiarsi a un punto solo schiaccerebbe tutto lì
        for m in o.modifiers:
            if getattr(m, 'target', None) in pesanti: m.show_viewport = False; m.show_render = False
    bpy.context.window.scene = a.scenes[0]
    for s in prima: bpy.data.scenes.remove(s)
