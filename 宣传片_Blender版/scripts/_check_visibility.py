"""调试用：检查各镜头关键帧上面板与标签的 hide_render 状态。"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy  # noqa: E402

import scene as S  # noqa: E402


def run():
    sc = S.reset_scene()
    S.set_engine(sc, "EEVEE", 0, "preview")
    S.build_world(sc)
    S.build_sun(sc)
    S.build_fill_lights(sc)
    ocean = S.build_ocean(sc)
    S.animate_ocean(ocean, sc)
    boat = S.build_sailboat()
    S.animate_sailboat(boat, sc)
    panels = S.build_ui_panels(sc)
    S.animate_ui_panels(panels, sc)
    cam = S.build_camera(sc)
    S.animate_camera(cam, sc)
    S.animate_dof(cam, sc)
    texts = S.build_texts(sc)
    S.setup_compositor(sc)
    for frame in (1, 100, 200, 300, 425, 500, 650, 700):
        sc.frame_set(frame)
        bpy.context.view_layer.update()
        states = [(p[0].name, p[0].hide_render, p[2].name, p[2].hide_render) for p in panels]
        tstates = [(t.name, t.hide_render) for t in texts]
        print("CHK", frame, states, tstates)


run()
