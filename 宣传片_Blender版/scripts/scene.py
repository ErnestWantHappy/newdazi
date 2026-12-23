"""
《风起时·向海而行》Blender 场景脚本

整体思路：帆船取自平台标识（蓝绿配色的帆船），把二维标识三维化为实体模型，
放在程序化生成的海面上，配合黎明天空、体积光和玻璃界面板，按帧驱动动画。
所有随机过程固定种子，保证每帧可确定重建。

用法：
  blender --background --python scene.py -- --mode still --shot 03 --frame 1
  blender --background --python scene.py -- --mode anim  --shot 03
"""

import argparse
import math
import os
import random
import sys

import bpy
from mathutils import Euler, Matrix, Vector


# ----------------------------------------------------------------------------
# 参数与常量
# ----------------------------------------------------------------------------

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "assets")
BUILD = os.path.join(ROOT, "build")
FPS = 25
RESOLUTION_PERCENT = {"preview": 40, "final": 100}

# 镜头表：(镜号, 起始秒, 结束秒)
SHOTS = [
    ("01", 0.0, 6.0),
    ("02", 6.0, 14.0),
    ("03", 14.0, 20.0),
    ("04", 20.0, 26.0),
    ("05", 26.0, 30.0),
]
TOTAL_SECONDS = SHOTS[-1][2]

PALETTE = {
    "navy": (0.02, 0.09, 0.16, 1),
    "sail_green": (0.10, 0.62, 0.36, 1),
    "sail_teal": (0.05, 0.48, 0.52, 1),
    "hull_blue": (0.06, 0.30, 0.55, 1),
    "wave_cyan": (0.10, 0.55, 0.70, 1),
    "warm": (1.0, 0.78, 0.52, 1),
    "ivory": (0.96, 0.95, 0.90, 1),
}


def parse_args():
    argv = sys.argv
    argv = argv[argv.index("--") + 1:] if "--" in argv else []
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", choices=["still", "anim", "probe"], default="still")
    parser.add_argument("--shot", default="01")
    parser.add_argument("--frame", type=int, default=1)
    parser.add_argument("--quality", choices=["preview", "final"], default="preview")
    parser.add_argument("--samples", type=int, default=0)
    parser.add_argument("--engine", choices=["EEVEE", "CYCLES"], default="EEVEE")
    parser.add_argument("--out", default="")
    parser.add_argument("--out-dir", default="", help="动画帧输出目录（默认 build/frames/<镜号>）")
    return parser.parse_args(argv)


def shot_bounds(shot_id):
    for sid, start, end in SHOTS:
        if sid == shot_id:
            return start, end
    raise ValueError(f"未知镜号 {shot_id}")


def clamp01(value):
    return max(0.0, min(1.0, value))


def smoothstep(edge0, edge1, x):
    t = clamp01((x - edge0) / max(1e-9, edge1 - edge0))
    return t * t * (3 - 2 * t)


def ease_in_out(t):
    t = clamp01(t)
    return t * t * (3 - 2 * t)


def lerp(a, b, t):
    return a + (b - a) * t


def lerp_vec(a, b, t):
    return Vector(a).lerp(Vector(b), t)


# ----------------------------------------------------------------------------
# 场景重置与基础设置
# ----------------------------------------------------------------------------

def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.fps = FPS
    scene.render.fps_base = 1.0
    scene.frame_start = 1
    scene.frame_end = int(TOTAL_SECONDS * FPS)
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGB"
    scene.render.film_transparent = False
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Punchy"
    scene.render.use_motion_blur = True
    scene.render.motion_blur_shutter = 0.5
    return scene


def set_engine(scene, engine, samples, quality):
    if engine == "CYCLES":
        scene.render.engine = "CYCLES"
        scene.cycles.samples = samples or (48 if quality == "preview" else 256)
        scene.cycles.use_denoising = True
        scene.cycles.use_adaptive_sampling = True
        scene.cycles.adaptive_threshold = 0.05 if quality == "preview" else 0.01
        prefs = bpy.context.preferences.addons["cycles"].preferences
        prefs.compute_device_type = "OPTIX"
        prefs.get_devices()
        for device in prefs.devices:
            device.use = device.type == "OPTIX"
        scene.cycles.device = "GPU"
    else:
        scene.render.engine = "BLENDER_EEVEE"
        scene.eevee.taa_render_samples = samples or (32 if quality == "preview" else 128)
        scene.eevee.use_raytracing = True
        scene.eevee.use_shadows = True
    scene.render.resolution_percentage = RESOLUTION_PERCENT[quality]
    scene.render.resolution_x = 1920
    scene.render.resolution_y = 1080


# ----------------------------------------------------------------------------
# 材质辅助
# ----------------------------------------------------------------------------

def principled_material(name, base_color, roughness=0.4, metallic=0.0, emission=None, emission_strength=0.0, alpha=1.0, transmission=0.0):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    bsdf = nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = base_color
    bsdf.inputs["Roughness"].default_value = roughness
    bsdf.inputs["Metallic"].default_value = metallic
    if "Alpha" in bsdf.inputs:
        bsdf.inputs["Alpha"].default_value = alpha
    if transmission and "Transmission Weight" in bsdf.inputs:
        bsdf.inputs["Transmission Weight"].default_value = transmission
    if emission is not None:
        bsdf.inputs["Emission Color"].default_value = emission
        bsdf.inputs["Emission Strength"].default_value = emission_strength
    if alpha < 1.0:
        mat.surface_render_method = "BLENDED"
    return mat


def image_emission_material(name, image_path, strength=1.6, alpha_from_image=True):
    """UI 截图用自发光材质，贴在玻璃板正面上保证可读。"""
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    bsdf = nodes.get("Principled BSDF")
    tex = nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(image_path, check_existing=True)
    tex.interpolation = "Cubic"
    tex.extension = "CLIP"
    links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    links.new(tex.outputs["Color"], bsdf.inputs["Emission Color"])
    bsdf.inputs["Emission Strength"].default_value = strength
    bsdf.inputs["Roughness"].default_value = 0.6
    if alpha_from_image:
        links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    return mat


def emission_material(name, color, strength):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    nodes.clear()
    out = nodes.new("ShaderNodeOutputMaterial")
    emit = nodes.new("ShaderNodeEmission")
    emit.inputs["Color"].default_value = color
    emit.inputs["Strength"].default_value = strength
    mat.node_tree.links.new(emit.outputs["Emission"], out.inputs["Surface"])
    return mat


# ----------------------------------------------------------------------------
# 海面：程序化网格 + 波浪置换 + 泡沫
# ----------------------------------------------------------------------------

def build_ocean(scene):
    # 使用 Blender 专门的海洋修改器：自带波浪谱与泡沫，比噪声置换真实得多
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, 0, 0))
    ocean = bpy.context.active_object
    ocean.name = "Ocean"
    ocean.scale = (220, 220, 1)
    bpy.ops.object.transform_apply(scale=True)
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.subdivide(number_cuts=180)
    bpy.ops.object.mode_set(mode="OBJECT")
    bpy.ops.object.shade_smooth()

    ocean_mod = ocean.modifiers.new("Ocean", type="OCEAN")
    # 用 DISPLACE 模式在已有网格上位移，避免 GENERATE 模式在相机近处留下几何空洞（黑边）
    ocean_mod.geometry_mode = "DISPLACE"
    ocean_mod.spatial_size = 60
    ocean_mod.wind_velocity = 6.5
    ocean_mod.wave_scale = 0.9
    ocean_mod.choppiness = 0.9
    ocean_mod.wave_alignment = 0.3
    ocean_mod.wave_direction = math.radians(25)
    ocean_mod.damping = 0.5
    # 泡沫层在 EEVEE 低采样下会成块，关闭后靠材质波纹与高光表现水感
    ocean_mod.use_foam = False
    ocean_mod.spectrum = "PHILLIPS"
    ocean_mod.repeat_x = 3
    ocean_mod.repeat_y = 3
    ocean_mod.depth = 20

    mat = bpy.data.materials.new("OceanMaterial")
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    bsdf = nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = (0.004, 0.035, 0.075, 1)
    bsdf.inputs["Roughness"].default_value = 0.3
    bsdf.inputs["Metallic"].default_value = 0.0
    if "IOR" in bsdf.inputs:
        bsdf.inputs["IOR"].default_value = 1.33
    if "Coat Weight" in bsdf.inputs:
        bsdf.inputs["Coat Weight"].default_value = 0.18
        bsdf.inputs["Coat Roughness"].default_value = 0.3

    # 细碎波纹法线：两层噪声叠加，让近景水面有细碎起伏
    noise = nodes.new("ShaderNodeTexNoise")
    noise.inputs["Scale"].default_value = 2.4
    noise.inputs["Detail"].default_value = 8.0
    noise.inputs["Roughness"].default_value = 0.62
    noise.inputs["Distortion"].default_value = 0.35
    bump = nodes.new("ShaderNodeBump")
    bump.inputs["Strength"].default_value = 0.22
    bump.inputs["Distance"].default_value = 0.25
    links.new(noise.outputs["Fac"], bump.inputs["Height"])
    links.new(bump.outputs["Normal"], bsdf.inputs["Normal"])
    ocean.data.materials.append(mat)
    return ocean


def _legacy_ocean(scene):
    """备用：噪声置换海面（保留供对照，默认不使用）。"""
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, 0, 0))
    ocean = bpy.context.active_object
    ocean.name = "Ocean"
    ocean.scale = (160, 160, 1)
    bpy.ops.object.transform_apply(scale=True)
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.subdivide(number_cuts=400)
    bpy.ops.object.mode_set(mode="OBJECT")

    mat = bpy.data.materials.new("OceanMaterial")
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    bsdf = nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = (0.004, 0.035, 0.075, 1)
    bsdf.inputs["Roughness"].default_value = 0.14
    bsdf.inputs["Metallic"].default_value = 0.0
    if "IOR" in bsdf.inputs:
        bsdf.inputs["IOR"].default_value = 1.33
    if "Coat Weight" in bsdf.inputs:
        bsdf.inputs["Coat Weight"].default_value = 0.35
        bsdf.inputs["Coat Roughness"].default_value = 0.12

    # 两层噪声叠加做细碎波纹法线
    noise = nodes.new("ShaderNodeTexNoise")
    noise.inputs["Scale"].default_value = 1.6
    noise.inputs["Detail"].default_value = 8.0
    noise.inputs["Roughness"].default_value = 0.6
    noise.inputs["Distortion"].default_value = 0.3
    bump = nodes.new("ShaderNodeBump")
    bump.inputs["Strength"].default_value = 0.25
    bump.inputs["Distance"].default_value = 0.3
    links.new(noise.outputs["Fac"], bump.inputs["Height"])
    links.new(bump.outputs["Normal"], bsdf.inputs["Normal"])
    ocean.data.materials.append(mat)

    # 几何置换：让海面有真实起伏（而非仅法线贴图），大尺度缓波
    tex = bpy.data.textures.new("OceanWaves", type="CLOUDS")
    tex.noise_scale = 6.5
    tex.noise_depth = 3
    mod = ocean.modifiers.new("Displace", type="DISPLACE")
    mod.texture = tex
    mod.strength = 0.55
    mod.mid_level = 0.5
    mod.texture_coords = "GLOBAL"
    ocean.data.materials[0] = mat
    return ocean


def animate_ocean(ocean, scene):
    """海洋修改器自带时间维度：直接给 time 属性打关键帧即可让海水流动。"""
    ocean_mod = ocean.modifiers["Ocean"]
    ocean_mod.time = 0.0
    ocean_mod.keyframe_insert("time", frame=1)
    ocean_mod.time = TOTAL_SECONDS * 0.9
    ocean_mod.keyframe_insert("time", frame=scene.frame_end)
    set_linear(ocean_mod)


def set_linear(id_block):
    """把所有关键帧改为线性插值。

    Blender 5.x 使用分层 Action（layers/strips/channelbag），旧版直接是 action.fcurves，
    这里两种结构都兼容，避免因版本差异报错。
    """
    # 修改器、节点等子 ID 的动画数据挂在所属物体（id_data）上
    owner = id_block.id_data if hasattr(id_block, "id_data") and id_block.id_data is not id_block else id_block
    anim = getattr(owner, "animation_data", None) or getattr(id_block, "animation_data", None)
    if not anim or not anim.action:
        return
    action = anim.action
    fcurves = []
    if hasattr(action, "fcurves"):
        fcurves.extend(action.fcurves)
    if hasattr(action, "layers"):
        for layer in action.layers:
            for strip in layer.strips:
                for bag in getattr(strip, "channelbags", []):
                    fcurves.extend(bag.fcurves)
    for fcurve in fcurves:
        # hide_render 等布尔属性必须保持 CONSTANT 插值，否则隐藏区间内会被错误插值成可见
        if fcurve.data_path.endswith("hide_render") or fcurve.data_path.endswith("hide_viewport"):
            for kp in fcurve.keyframe_points:
                kp.interpolation = "CONSTANT"
            continue
        for kp in fcurve.keyframe_points:
            kp.interpolation = "LINEAR"


# ----------------------------------------------------------------------------
# 帆船：按照标识的蓝绿帆船做三维化
# ----------------------------------------------------------------------------

def build_sailboat():
    """帆船由船体、桅杆、主帆、前帆、船头波浪线条组成，配色取自标识。"""
    boat = bpy.data.objects.new("Sailboat", None)
    bpy.context.scene.collection.objects.link(boat)

    mats = {
        "hull": principled_material("Hull", PALETTE["hull_blue"], roughness=0.3, metallic=0.1),
        "hull_dark": principled_material("HullDark", (0.03, 0.16, 0.32, 1), roughness=0.35),
        "sail_main": principled_material("SailMain", PALETTE["sail_green"], roughness=0.55, emission=PALETTE["sail_green"], emission_strength=0.15),
        "sail_front": principled_material("SailFront", PALETTE["sail_teal"], roughness=0.55, emission=PALETTE["sail_teal"], emission_strength=0.12),
        "mast": principled_material("Mast", (0.85, 0.88, 0.92, 1), roughness=0.25, metallic=0.9),
        "wave": principled_material("WaveAccent", PALETTE["wave_cyan"], roughness=0.3, emission=PALETTE["wave_cyan"], emission_strength=0.4),
    }

    # 船体：用拉伸的椭圆再切平底，做出流线船身。整体抬高 0.45 让船身露在水面之上
    HULL_Z = 1.1
    bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=24, radius=1, location=(0, 0, HULL_Z))
    hull = bpy.context.active_object
    hull.name = "Hull"
    hull.scale = (2.4, 0.75, 0.55)
    bpy.ops.object.transform_apply(scale=True)
    # 切掉上半部分，只留下半船体
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.bisect(plane_co=(0, 0, HULL_Z + 0.05), plane_no=(0, 0, 1), clear_inner=False, clear_outer=True)
    bpy.ops.object.mode_set(mode="OBJECT")
    hull.data.materials.append(mats["hull"])
    hull.parent = boat

    # 船舷一圈深色描边，模拟标识中的深蓝线条
    bpy.ops.mesh.primitive_torus_add(major_radius=1.0, minor_radius=0.06, major_segments=64, minor_segments=12, location=(0, 0, HULL_Z + 0.05))
    rim = bpy.context.active_object
    rim.name = "HullRim"
    rim.scale = (2.4, 0.75, 0.5)
    bpy.ops.object.transform_apply(scale=True)
    rim.data.materials.append(mats["hull_dark"])
    rim.parent = boat

    # 甲板
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, 0, HULL_Z + 0.06))
    deck = bpy.context.active_object
    deck.name = "Deck"
    deck.scale = (2.35, 0.7, 1)
    bpy.ops.object.transform_apply(scale=True)
    deck.data.materials.append(mats["hull_dark"])
    deck.parent = boat

    # 桅杆
    bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=0.05, depth=3.4, location=(0.1, 0, HULL_Z + 1.75))
    mast = bpy.context.active_object
    mast.name = "Mast"
    mast.data.materials.append(mats["mast"])
    mast.parent = boat

    # 主帆：饱满一点，底边更宽，对应标识里的大绿帆
    main_sail = make_sail("MainSail", [(0.12, 0, HULL_Z + 0.3), (0.12, 0, HULL_Z + 3.3), (-2.0, 0, HULL_Z + 0.5)], mats["sail_main"], bulge=-0.22)
    main_sail.parent = boat

    # 前帆（标识左侧的细长蓝帆）
    front_sail = make_sail("FrontSail", [(0.12, 0, HULL_Z + 0.35), (0.15, 0, HULL_Z + 3.1), (1.95, 0, HULL_Z + 0.45)], mats["sail_front"], bulge=0.14)
    front_sail.parent = boat

    # 船头装饰：几条弯曲的青色波浪线条（对应标识底部的水波）
    for i, (y_off, z_off, length) in enumerate([(-0.95, 0.02, 1.6), (0.0, -0.08, 2.0), (0.95, -0.02, 1.4)]):
        curve = make_wave_curve(f"WaveAccent{i}", length=length, y=y_off, z=z_off)
        curve.data.materials.append(mats["wave"])
        curve.parent = boat

    # 旗子（桅杆顶的小飘带，标识顶端的蓝色飘带）
    bpy.ops.mesh.primitive_plane_add(size=0.5, location=(0.1, 0, HULL_Z + 3.55))
    flag = bpy.context.active_object
    flag.name = "Flag"
    flag.scale = (0.9, 0.35, 1)
    flag.rotation_euler = Euler((math.radians(90), 0, math.radians(90)))
    flag.data.materials.append(principled_material("Flag", PALETTE["hull_blue"], roughness=0.5, emission=PALETTE["hull_blue"], emission_strength=0.2))
    flag.parent = boat

    return boat


def make_sail(name, points, material, bulge=0.0):
    """用三个点生成三角帆网格，并向外鼓起一点以接住光线。"""
    mesh = bpy.data.meshes.new(name)
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    verts = list(points)
    # 中间插入一排顶点做鼓起
    a, b, c = Vector(points[0]), Vector(points[1]), Vector(points[2])
    mid_ab = a.lerp(b, 0.5) + Vector((0, bulge, 0))
    mid_bc = b.lerp(c, 0.5) + Vector((0, bulge, 0))
    mid_ca = c.lerp(a, 0.5) + Vector((0, bulge, 0))
    center = (a + b + c) / 3 + Vector((0, bulge * 1.6, 0))
    verts = [tuple(a), tuple(b), tuple(c), tuple(mid_ab), tuple(mid_bc), tuple(mid_ca), tuple(center)]
    faces = [(0, 3, 6), (3, 1, 6), (1, 4, 6), (4, 2, 6), (2, 5, 6), (5, 0, 6)]
    mesh.from_pydata(verts, [], faces)
    mesh.update()
    # 平滑着色
    for poly in mesh.polygons:
        poly.use_smooth = True
    obj.data.materials.append(material)
    # 给帆一点厚度，避免单面渲染问题
    solidify = obj.modifiers.new("Solidify", type="SOLIDIFY")
    solidify.thickness = 0.03
    solidify.offset = 0
    return obj


def make_wave_curve(name, length, y, z):
    curve = bpy.data.curves.new(name, type="CURVE")
    curve.dimensions = "3D"
    curve.bevel_depth = 0.06
    curve.bevel_resolution = 4
    spline = curve.splines.new("BEZIER")
    spline.bezier_points.add(4)
    pts = [
        (-length, y, z),
        (-length * 0.5, y + 0.05, z + 0.12),
        (0, y, z),
        (length * 0.5, y - 0.05, z + 0.12),
        (length, y, z),
    ]
    for bp, co in zip(spline.bezier_points, pts):
        bp.co = co
        bp.handle_left_type = "AUTO"
        bp.handle_right_type = "AUTO"
    obj = bpy.data.objects.new(name, curve)
    bpy.context.scene.collection.objects.link(obj)
    return obj


def animate_sailboat(boat, scene):
    """帆船从远处驶近，整体沿 +Y 方向前进，并轻微起伏与摇摆。"""
    f0, f1 = 1, scene.frame_end
    boat.location = (-2.5, -18, 0)
    boat.keyframe_insert("location", frame=f0)
    boat.location = (2.5, 6, 0)
    boat.keyframe_insert("location", frame=f1)
    # 用正弦函数烘焙起伏：每帧插入 Z 和旋转关键帧
    for frame in range(f0, f1 + 1, 2):
        t = (frame - f0) / FPS
        boat.location.z = 0.35 * math.sin(t * 1.3) + 0.18 * math.sin(t * 2.7 + 1.0)
        boat.rotation_euler = Euler((
            math.radians(3.5) * math.sin(t * 1.1),
            math.radians(5.0) * math.sin(t * 0.9 + 0.6),
            math.radians(6.0) * math.sin(t * 0.5),
        ), "XYZ")
        boat.keyframe_insert("location", frame=frame, index=2)
        boat.keyframe_insert("rotation_euler", frame=frame)
    set_linear(boat)
    # 船体整体缩一点，让它在开阔海面里显得更远、更有空间感
    boat.scale = (0.8, 0.8, 0.8)


# ----------------------------------------------------------------------------
# 天空与世界
# ----------------------------------------------------------------------------

def build_world(scene):
    world = bpy.data.worlds.new("DawnWorld")
    scene.world = world
    world.use_nodes = True
    nodes = world.node_tree.nodes
    links = world.node_tree.links
    nodes.clear()
    out = nodes.new("ShaderNodeOutputWorld")
    bg = nodes.new("ShaderNodeBackground")
    bg.inputs["Strength"].default_value = 0.36

    # 用 Sky Texture（Nishita）做真实的大气散射天空
    sky = nodes.new("ShaderNodeTexSky")
    # Blender 5.x 把 NISHITA 改名为 MULTIPLE_SCATTERING，做兼容
    sky_types = [e.identifier for e in sky.bl_rna.properties["sky_type"].enum_items]
    sky.sky_type = "MULTIPLE_SCATTERING" if "MULTIPLE_SCATTERING" in sky_types else "NISHITA"
    # 太阳压得极低、几乎贴着海平线，形成深蓝到暖橙的黎明渐变
    sky.sun_elevation = math.radians(3.0)
    sky.sun_rotation = math.radians(90)
    for attr, value in (("altitude", 50), ("air_density", 1.4), ("dust_density", 0.9), ("sun_intensity", 0.4)):
        if hasattr(sky, attr):
            setattr(sky, attr, value)
    links.new(sky.outputs["Color"], bg.inputs["Color"])
    links.new(bg.outputs["Background"], out.inputs["Surface"])
    return world


def build_sun(scene):
    light_data = bpy.data.lights.new("Sun", type="SUN")
    light_data.energy = 1.4
    light_data.color = (1.0, 0.80, 0.58)
    light_data.angle = math.radians(3.0)
    sun = bpy.data.objects.new("Sun", light_data)
    scene.collection.objects.link(sun)
    # 低角度晨光
    sun.rotation_euler = Euler((math.radians(88), 0, math.radians(-35)), "XYZ")
    return sun


def build_fill_lights(scene):
    """冷色补光与暖色轮廓光，拉开船体与海面的层次。"""
    fill_data = bpy.data.lights.new("FillCold", type="AREA")
    fill_data.energy = 500
    fill_data.color = (0.55, 0.72, 1.0)
    fill_data.size = 12
    fill = bpy.data.objects.new("FillCold", fill_data)
    fill.location = (-14, -6, 9)
    fill.rotation_euler = Euler((math.radians(55), 0, math.radians(-55)), "XYZ")
    scene.collection.objects.link(fill)

    rim_data = bpy.data.lights.new("RimWarm", type="AREA")
    rim_data.energy = 900
    rim_data.color = (1.0, 0.72, 0.45)
    rim_data.size = 8
    rim = bpy.data.objects.new("RimWarm", rim_data)
    rim.location = (10, 12, 6)
    rim.rotation_euler = Euler((math.radians(70), 0, math.radians(140)), "XYZ")
    scene.collection.objects.link(rim)
    return fill, rim


# ----------------------------------------------------------------------------
# 玻璃界面面板：展示真实产品界面
# ----------------------------------------------------------------------------

UI_PANELS = [
    # (素材名, 标签, 位置, 宽度, 绕 Z 轴朝向角度)——围成一条浅弧，像展开的画卷
    ("ui_books", "教材与资源", (-17.0, 9.0, 8.6), 11.0, 26),
    ("ui_exam", "多维度测评", (-5.8, 6.0, 12.0), 11.0, 9),
    ("ui_teacher", "教师批改", (5.8, 6.0, 12.0), 11.0, -9),
    ("ui_research", "教研共享", (17.0, 9.0, 8.6), 11.0, -26),
]


def build_ui_panels(scene):
    panels = []
    for name, label, loc, width, yaw in UI_PANELS:
        aspect = 1823 / (681 if name == "ui_books" else 678 if name == "ui_exam" else 665 if name == "ui_teacher" else 520)
        height = width / aspect
        bpy.ops.mesh.primitive_plane_add(size=1, location=loc)
        panel = bpy.context.active_object
        panel.name = f"Panel_{name}"
        panel.scale = (width, height, 1)
        bpy.ops.object.transform_apply(scale=True)
        panel.rotation_euler = Euler((math.radians(90), 0, math.radians(yaw)), "XYZ")
        panel.data.materials.append(image_emission_material(f"UI_{name}", os.path.join(ASSETS, f"{name}.png"), strength=2.2))
        # 玻璃背板
        bpy.ops.mesh.primitive_cube_add(size=1, location=(loc[0], loc[1] + 0.12, loc[2]))
        back = bpy.context.active_object
        back.name = f"PanelBack_{name}"
        back.scale = (width + 0.5, 0.08, height + 0.5)
        bpy.ops.object.transform_apply(scale=True)
        back.rotation_euler = Euler((math.radians(90), 0, math.radians(yaw)), "XYZ")
        glass = principled_material(f"Glass_{name}", (0.7, 0.85, 0.95, 1), roughness=0.05, alpha=0.12, transmission=0.9)
        back.data.materials.append(glass)
        # 标签文字
        text = make_text(label, os.path.join(ASSETS, "NotoSansSC-Regular.otf"), size=0.75, color=PALETTE["ivory"], strength=2.6)
        # 标签贴在面板左下角正前方，保证永远与面板同时进出画面，不会单独穿帮
        text.location = (loc[0] - width * 0.42, loc[1] - 0.15, loc[2] - height / 2 + 0.55)
        text.rotation_euler = Euler((math.radians(90), 0, math.radians(yaw)), "XYZ")
        text.data.align_x = "LEFT"
        panels.append((panel, back, text))
    return panels


def make_text(content, font_path, size=1.0, color=(1, 1, 1, 1), strength=3.0, align="CENTER"):
    """用字体对象生成文字，并转为发光材质，保证在深色海面上清晰。"""
    curve = bpy.data.curves.new(name=f"Text_{content[:8]}", type="FONT")
    curve.body = content
    curve.font = bpy.data.fonts.load(font_path, check_existing=True)
    curve.size = size
    curve.align_x = align
    curve.align_y = "CENTER"
    curve.extrude = 0.0
    obj = bpy.data.objects.new(f"Text_{content[:8]}", curve)
    bpy.context.scene.collection.objects.link(obj)
    obj.data.materials.append(emission_material(f"TextMat_{content[:8]}", color, strength))
    return obj


def animate_ui_panels(panels, scene):
    """面板在镜头 02 期间从海面下方升起并逐渐显现，镜头 03 保持，镜头 04 淡出。"""
    # 面板只在镜头 02（6-14s）出现：6.5s 开始升起，13s 开始退场，14s 前完全消失。
    # 镜头 03 是帆船特写，面板若残留会在画面边缘露出标签。
    f_in_start, f_in_end = 6.5 * FPS, 9.0 * FPS
    f_out_start, f_out_end = 13.0 * FPS, 13.9 * FPS
    for panel, back, text in panels:
        # 先把三件套各自的基准高度一次性存下来，避免循环中修改后基准漂移
        base_z = {panel: panel.location.z, back: back.location.z, text: text.location.z}
        # 出现前与消失后都真正隐藏
        for obj in (panel, back, text):
            obj.hide_render = True
            obj.keyframe_insert("hide_render", frame=1)
            obj.hide_render = False
            obj.keyframe_insert("hide_render", frame=int(f_in_start))
            obj.hide_render = False
            obj.keyframe_insert("hide_render", frame=int(f_out_end) - 1)
            obj.hide_render = True
            obj.keyframe_insert("hide_render", frame=int(f_out_end))
        # 初始在水面下方
        for obj in (panel, back, text):
            obj.location.z = base_z[obj] - 6.0
            obj.keyframe_insert("location", frame=1)
            obj.location.z = base_z[obj]
            obj.keyframe_insert("location", frame=f_in_end)
            obj.location.z = base_z[obj]
            obj.keyframe_insert("location", frame=f_out_start)
            obj.location.z = base_z[obj] + 5.0
            obj.keyframe_insert("location", frame=f_out_end)
            # 缩放：从 0.6 到 1
            obj.scale = (0.6, 0.6, 0.6)
            obj.keyframe_insert("scale", frame=f_in_start)
            obj.scale = (1, 1, 1)
            obj.keyframe_insert("scale", frame=f_in_end)
            obj.scale = (1, 1, 1)
            obj.keyframe_insert("scale", frame=f_out_start)
            obj.scale = (1.08, 1.08, 1.08)
            obj.keyframe_insert("scale", frame=f_out_end)
        # 缩放动画应以面板几何中心为轴，需要把原点放到中心——这里直接用物体原点（几何中心）即可


# ----------------------------------------------------------------------------
# 粒子：海面飞沫与光尘
# ----------------------------------------------------------------------------

def build_particles(scene):
    """用粒子系统做海面飞沫；用小 icosphere 做飘浮光尘。"""
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, -4, 0.3))
    emitter = bpy.context.active_object
    emitter.name = "SprayEmitter"
    emitter.scale = (9, 6, 1)
    bpy.ops.object.transform_apply(scale=True)
    emitter.show_instancer_for_render = False
    psys = emitter.modifiers.new("Spray", type="PARTICLE_SYSTEM").particle_system
    psys.settings.count = 900
    psys.settings.frame_start = 1
    psys.settings.frame_end = scene.frame_end
    psys.settings.lifetime = 40
    psys.settings.emit_from = "FACE"
    psys.settings.normal_factor = 2.5
    psys.settings.factor_random = 1.5
    psys.settings.render_type = "OBJECT"
    psys.settings.instance_object = make_spray_dot()
    psys.settings.particle_size = 0.12
    psys.settings.size_random = 0.6
    psys.settings.use_rotations = False
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, 2, 0.2))
    emitter2 = bpy.context.active_object
    emitter2.name = "SprayEmitter2"
    emitter2.scale = (14, 10, 1)
    bpy.ops.object.transform_apply(scale=True)
    emitter2.show_instancer_for_render = False
    psys2 = emitter2.modifiers.new("Spray", type="PARTICLE_SYSTEM").particle_system
    psys2.settings.count = 500
    psys2.settings.frame_start = 1
    psys2.settings.frame_end = scene.frame_end
    psys2.settings.lifetime = 60
    psys2.settings.emit_from = "FACE"
    psys2.settings.normal_factor = 1.2
    psys2.settings.factor_random = 1.0
    psys2.settings.render_type = "OBJECT"
    psys2.settings.instance_object = psys.settings.instance_object
    psys2.settings.particle_size = 0.06
    psys2.settings.size_random = 0.7
    return emitter, emitter2


def make_spray_dot():
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=0.5, location=(0, 0, -30))
    dot = bpy.context.active_object
    dot.name = "SprayDot"
    dot.data.materials.append(emission_material("SprayMat", (0.75, 0.9, 1.0, 1), 1.5))
    dot.hide_render = True
    dot.hide_viewport = True
    return dot


# ----------------------------------------------------------------------------
# 相机
# ----------------------------------------------------------------------------

def build_camera(scene):
    cam_data = bpy.data.cameras.new("Camera")
    cam_data.lens = 35
    cam_data.sensor_width = 36
    cam_data.dof.use_dof = True
    cam_data.dof.focus_distance = 18
    cam_data.dof.aperture_fstop = 2.8
    cam = bpy.data.objects.new("Camera", cam_data)
    scene.collection.objects.link(cam)
    scene.camera = cam
    return cam


def animate_camera(cam, scene):
    """五段镜头共用一个相机，用关键帧模拟剪辑：每段起点硬切。"""
    # 镜头 01（0-6s）：低机位远望，帆船从远处驶来，缓推
    cam.location = (0, -44, 5.0)
    cam.rotation_euler = Euler((math.radians(85), 0, 0), "XYZ")
    cam.keyframe_insert("location", frame=1)
    cam.keyframe_insert("rotation_euler", frame=1)
    cam.location = (0, -36, 5.6)
    cam.keyframe_insert("location", frame=int(6 * FPS))
    cam.keyframe_insert("rotation_euler", frame=int(6 * FPS))

    # 镜头 02（6-14s）：升高侧移，四块玻璃面板升起，相机后退展示全景
    cam.location = (-13, -50, 10.5)
    cam.rotation_euler = Euler((math.radians(80), 0, math.radians(-12)), "XYZ")
    cam.keyframe_insert("location", frame=int(6 * FPS) + 1)
    cam.keyframe_insert("rotation_euler", frame=int(6 * FPS) + 1)
    cam.location = (0, -60, 11.0)
    cam.rotation_euler = Euler((math.radians(82), 0, 0), "XYZ")
    cam.keyframe_insert("location", frame=int(14 * FPS))
    cam.keyframe_insert("rotation_euler", frame=int(14 * FPS))

    # 镜头 03（14-20s）：推近帆船，海面飞沫
    cam.location = (5.5, -12, 2.2)
    cam.rotation_euler = Euler((math.radians(84), 0, math.radians(22)), "XYZ")
    cam.keyframe_insert("location", frame=int(14 * FPS) + 1)
    cam.keyframe_insert("rotation_euler", frame=int(14 * FPS) + 1)
    cam.location = (3.5, -8.5, 2.6)
    cam.rotation_euler = Euler((math.radians(85), 0, math.radians(16)), "XYZ")
    cam.keyframe_insert("location", frame=int(20 * FPS))
    cam.keyframe_insert("rotation_euler", frame=int(20 * FPS))

    # 镜头 04（20-26s）：跟随帆船向朝阳，文字浮现
    cam.location = (-4, -10, 3.2)
    cam.rotation_euler = Euler((math.radians(82), 0, math.radians(-20)), "XYZ")
    cam.keyframe_insert("location", frame=int(20 * FPS) + 1)
    cam.keyframe_insert("rotation_euler", frame=int(20 * FPS) + 1)
    cam.location = (-2.5, -6, 3.6)
    cam.rotation_euler = Euler((math.radians(83), 0, math.radians(-12)), "XYZ")
    cam.keyframe_insert("location", frame=int(26 * FPS))
    cam.keyframe_insert("rotation_euler", frame=int(26 * FPS))

    # 镜头 05（26-30s）：落版，相机拉高拉远，帆船退为下方点缀，文字占据上半部分
    cam.location = (0, -22, 6.5)
    cam.rotation_euler = Euler((math.radians(80), 0, 0), "XYZ")
    cam.keyframe_insert("location", frame=int(26 * FPS) + 1)
    cam.keyframe_insert("rotation_euler", frame=int(26 * FPS) + 1)
    cam.location = (0, -24, 7.0)
    cam.keyframe_insert("location", frame=scene.frame_end)
    cam.keyframe_insert("rotation_euler", frame=scene.frame_end)
    set_linear(cam)


def animate_dof(cam, scene):
    """对焦距离跟随帆船位置，保证主体清晰、远景虚化。"""
    cam.data.dof.focus_distance = 26
    cam.data.dof.keyframe_insert("focus_distance", frame=1)
    cam.data.dof.focus_distance = 24
    cam.data.dof.keyframe_insert("focus_distance", frame=int(6 * FPS))
    cam.data.dof.focus_distance = 42
    cam.data.dof.keyframe_insert("focus_distance", frame=int(6 * FPS) + 1)
    cam.data.dof.focus_distance = 44
    cam.data.dof.keyframe_insert("focus_distance", frame=int(14 * FPS))
    cam.data.dof.focus_distance = 10
    cam.data.dof.keyframe_insert("focus_distance", frame=int(14 * FPS) + 1)
    cam.data.dof.keyframe_insert("focus_distance", frame=int(20 * FPS))
    cam.data.dof.focus_distance = 10
    cam.data.dof.keyframe_insert("focus_distance", frame=int(20 * FPS) + 1)
    cam.data.dof.keyframe_insert("focus_distance", frame=int(26 * FPS))
    cam.data.dof.focus_distance = 22
    cam.data.dof.keyframe_insert("focus_distance", frame=int(26 * FPS) + 1)
    cam.data.dof.focus_distance = 24
    cam.data.dof.keyframe_insert("focus_distance", frame=scene.frame_end)


def build_texts(scene):
    """镜头 04 的口号与镜头 05 的落版文字。"""
    serif = os.path.join(ASSETS, "NotoSerifSC-Light.otf")
    sans = os.path.join(ASSETS, "NotoSansSC-Regular.otf")
    slogan = make_text("让教学更从容，让成长被看见", serif, size=1.6, color=PALETTE["ivory"], strength=3.2)
    slogan.location = (0, 7.5, 5.0)
    slogan.rotation_euler = Euler((math.radians(90), 0, 0), "XYZ")

    # 落版三件套放在同一 Y 平面上，保证透视对齐（logo 在产品名正上方）
    brand = make_text("信息科技学业测评平台", sans, size=1.5, color=PALETTE["ivory"], strength=3.0)
    brand.location = (0, 8.0, 6.2)
    brand.rotation_euler = Euler((math.radians(90), 0, 0), "XYZ")

    tagline = make_text("让教学更从容，让成长被看见", serif, size=0.9, color=(0.78, 0.9, 1.0, 1), strength=2.4)
    tagline.location = (0, 8.0, 5.0)
    tagline.rotation_euler = Euler((math.radians(90), 0, 0), "XYZ")

    # 落版标识：把 logo 贴在一个面向相机的平面上
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, 8.0, 8.4))
    logo = bpy.context.active_object
    logo.name = "Logo"
    logo.scale = (2.6, 2.6, 1)
    bpy.ops.object.transform_apply(scale=True)
    logo.rotation_euler = Euler((math.radians(90), 0, 0), "XYZ")
    logo.data.materials.append(logo_material(os.path.join(ASSETS, "logo.png")))

    # 口号只在镜头 04（20-26s）出现；落版元素只在镜头 05（26-30s）出现。
    # 用 hide_render 关键帧做真正的隐藏/显示，避免提前穿帮。
    f_in = int(21.0 * FPS)
    f_full = int(23.0 * FPS)
    f_out = int(25.5 * FPS)
    f_end04 = int(26.0 * FPS)
    for obj, show_from, show_to in ((slogan, f_in, f_end04), (brand, f_end04 + 1, None), (tagline, f_end04 + 1, None), (logo, f_end04 + 1, None)):
        obj.hide_render = True
        obj.keyframe_insert("hide_render", frame=1)
        obj.hide_render = False
        obj.keyframe_insert("hide_render", frame=show_from)
        if show_to is not None:
            obj.hide_render = True
            obj.keyframe_insert("hide_render", frame=show_to)

    # 口号浮现动画（位置上移 + 轻微放大）
    slogan.location.z = 3.0
    slogan.keyframe_insert("location", frame=f_in)
    slogan.location.z = 4.4
    slogan.keyframe_insert("location", frame=f_full)
    slogan.location.z = 4.4
    slogan.keyframe_insert("location", frame=f_out)
    slogan.scale = (1, 1, 1)
    slogan.keyframe_insert("scale", frame=f_out)
    slogan.scale = (1.12, 1.12, 1.12)
    slogan.keyframe_insert("scale", frame=f_end04)

    # 落版文字与标识在镜头 05 从下方浮入
    for obj, delay in ((brand, 0.3), (tagline, 0.6), (logo, 0.0)):
        start = f_end04 + 1 + int(delay * FPS)
        base = obj.location.copy()
        obj.location.z = base.z - 1.2
        obj.keyframe_insert("location", frame=start)
        obj.scale = (0.9, 0.9, 0.9)
        obj.keyframe_insert("scale", frame=start)
        obj.location.z = base.z
        obj.keyframe_insert("location", frame=min(scene.frame_end, start + int(1.0 * FPS)))
        obj.scale = (1, 1, 1)
        obj.keyframe_insert("scale", frame=min(scene.frame_end, start + int(1.0 * FPS)))
    set_linear(slogan)
    for obj in (brand, tagline, logo):
        set_linear(obj)
    return slogan, brand, tagline, logo


def logo_material(path):
    """Logo 贴图：透明区域使用 Alpha 透明。"""
    mat = bpy.data.materials.new("LogoMat")
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    bsdf = nodes.get("Principled BSDF")
    tex = nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(path, check_existing=True)
    tex.interpolation = "Cubic"
    tex.extension = "CLIP"
    links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    links.new(tex.outputs["Color"], bsdf.inputs["Emission Color"])
    bsdf.inputs["Emission Strength"].default_value = 1.0
    links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    mat.surface_render_method = "BLENDED"
    return mat


# ----------------------------------------------------------------------------
# 合成：辉光与镜头光晕
# ----------------------------------------------------------------------------

def setup_compositor(scene):
    # Blender 5.x 把合成器改为独立的 compositing_node_group，旧版是 scene.node_tree
    scene.use_nodes = True
    if hasattr(scene, "compositing_node_group"):
        tree = bpy.data.node_groups.new("PromoComp", "CompositorNodeTree")
        scene.compositing_node_group = tree
    else:
        tree = scene.node_tree
    tree.nodes.clear()
    rl = tree.nodes.new("CompositorNodeRLayers")
    glare = tree.nodes.new("CompositorNodeGlare")
    if hasattr(tree, "interface"):
        # 5.x 节点组模式：输出要在接口上声明，再用 Group Output 节点接出去
        tree.interface.new_socket("Image", in_out="OUTPUT", socket_type="NodeSocketColor")
        comp = tree.nodes.new("NodeGroupOutput")
    else:
        comp = tree.nodes.new("CompositorNodeComposite")
    tree.links.new(rl.outputs["Image"], glare.inputs["Image"])
    tree.links.new(glare.outputs["Image"], comp.inputs["Image"])
    # 5.x 辉光参数全部是输入插槽；旧版是属性。两种都兼容
    def set_input(node, name, value):
        if name in node.inputs:
            node.inputs[name].default_value = value
            return True
        return False
    if not set_input(glare, "Type", "Fog Glow"):
        glare.glare_type = "FOG_GLOW"
    if not set_input(glare, "Quality", "High"):
        glare.quality = "HIGH"
    if not set_input(glare, "Threshold", 1.2):
        glare.threshold = 1.2
    if not set_input(glare, "Size", 0.6):
        glare.size = 7


# ----------------------------------------------------------------------------
# 主入口
# ----------------------------------------------------------------------------

def main():
    args = parse_args()
    scene = reset_scene()
    set_engine(scene, args.engine, args.samples, args.quality)

    build_world(scene)
    build_sun(scene)
    build_fill_lights(scene)
    ocean = build_ocean(scene)
    animate_ocean(ocean, scene)
    boat = build_sailboat()
    animate_sailboat(boat, scene)
    panels = build_ui_panels(scene)
    animate_ui_panels(panels, scene)
    build_particles(scene)
    cam = build_camera(scene)
    animate_camera(cam, scene)
    animate_dof(cam, scene)
    build_texts(scene)
    setup_compositor(scene)

    if args.mode == "probe":
        print("PROBE_OK", scene.render.engine, scene.render.resolution_x * scene.render.resolution_percentage // 100)
        return

    start, end = shot_bounds(args.shot)
    f_start = int(start * FPS) + 1
    f_end = int(end * FPS)
    if args.mode == "still":
        frame = args.frame if args.frame > 0 else (f_start + f_end) // 2
        scene.frame_set(frame)
        out_dir = os.path.join(BUILD, "stills")
        os.makedirs(out_dir, exist_ok=True)
        out = args.out or os.path.join(out_dir, f"{args.shot}_{args.quality}_f{frame:04d}.png")
        scene.render.filepath = out
        bpy.ops.render.render(write_still=True)
        print("STILL_DONE", out)
    elif args.mode == "anim":
        scene.frame_set(f_start)
        out_dir = args.out_dir or os.path.join(BUILD, "frames", args.shot)
        os.makedirs(out_dir, exist_ok=True)
        scene.render.filepath = os.path.join(out_dir, "frame_")
        scene.frame_start = f_start
        scene.frame_end = f_end
        bpy.ops.render.render(animation=True)
        print("ANIM_DONE", args.shot, f_start, f_end)


if __name__ == "__main__":
    main()
