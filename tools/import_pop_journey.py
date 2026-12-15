#!/usr/bin/env python3
"""Import the user's approved 1,000-scene prototype as lossless, mirrored tiles.

Usage: python tools/import_pop_journey.py /path/to/Jornada-pop-1000-fundos.zip
Requires Pillow and NumPy. The ZIP's walker is derived from the user's reference GIF.
"""
import argparse
import ast
import io
import json
import math
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
from random import Random
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import numpy as np
from PIL import Image, ImageDraw, ImageEnhance, ImageOps, PngImagePlugin

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / 'androidApp/src/main/assets/pop_journey'


def exact_tile(task):
    source, destination = task
    image = Image.open(source).convert('RGBA')
    if image.size != (640, 132):
        raise ValueError(f'Unexpected image size: {source}')
    left = image.crop((0, 0, 320, 132))
    if ImageOps.mirror(left).tobytes() != image.crop((320, 0, 640, 132)).tobytes():
        raise ValueError(f'Tile is not mirrored: {source}')
    pixels = np.asarray(left)
    colors, indices = np.unique(pixels.reshape(-1, 4), axis=0, return_inverse=True)
    meta = PngImagePlugin.PngInfo()
    meta.add_text('Software', 'CodeRabbit procedural scene, losslessly repacked')
    if len(colors) <= 256:
        palette = Image.fromarray(indices.reshape(132, 320).astype('uint8'))
        palette.putpalette(colors[:, :3].flatten().tolist())
        bits = 1 if len(colors) <= 2 else 2 if len(colors) <= 4 else 4 if len(colors) <= 16 else 8
        transparency = bytes(colors[:, 3]).rstrip(b'\xff')
        palette.save(destination, optimize=True, pnginfo=meta, bits=bits, transparency=transparency)
    else:
        left.save(destination, optimize=True, pnginfo=meta)
    with Image.open(destination) as result:
        if result.convert('RGBA').tobytes() != left.tobytes():
            raise ValueError(f'Image changed during packing: {source}')


def load_background_function():
    source = ROOT / 'tools/generate_lume_scene.py'
    tree = ast.parse(source.read_text(encoding='utf-8'))
    functions = {'rgb', 'toned', 'motif', 'mirrored', 'background'}
    constants = {'PALETTES', 'WATER'}
    nodes = [node for node in tree.body
             if (isinstance(node, ast.FunctionDef) and node.name in functions)
             or (isinstance(node, ast.Assign) and any(
                 isinstance(target, ast.Name) and target.id in constants for target in node.targets))]
    env = {'Image': Image, 'ImageDraw': ImageDraw, 'ImageOps': ImageOps,
           'ImageEnhance': ImageEnhance, 'Random': Random, 'math': math, 'H': 132}
    exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), env)
    return env['background']


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('zip', type=Path)
    args = parser.parse_args()
    with ZipFile(args.zip) as archive, TemporaryDirectory(prefix='lume-import-') as temp:
        catalog = json.loads(archive.read('catalogo.json'))['scenes']
        if len(catalog) != 1000 or [entry['id'] for entry in catalog] != list(range(1000)):
            raise ValueError('Expected the complete 1,000-scene prototype catalog')
        DEST.mkdir(parents=True, exist_ok=True)
        scratch = Path(temp)
        tasks = []
        for index in range(1000):
            for layer in ('far', 'mid', 'front'):
                name = f'{index:04d}_{layer}.png'
                src = scratch / name
                src.write_bytes(archive.read('assets/' + name))
                tasks.append((src, DEST / name))
        (DEST / 'walker.png').write_bytes(archive.read('assets/walker.png'))
        with ProcessPoolExecutor(max_workers=4) as pool:
            for count, _ in enumerate(pool.map(exact_tile, tasks, chunksize=12), 1):
                if count % 600 == 0:
                    print(f'{count}/3000 camadas importadas', flush=True)
        background = load_background_function()
        for entry in catalog:
            _, _, _, chimneys = background(1000 + entry['id'], entry['terrain'], entry['layout'], False)
            entry['chimneys'] = chimneys
        (DEST / 'scenes.json').write_text(json.dumps(
            {'provenance': 'CodeRabbit procedural scenes; walker from user reference GIF', 'scenes': catalog},
            ensure_ascii=False, separators=(',', ':')), encoding='utf-8')
        print('Importados 1.000 cenários e 24 poses', flush=True)


if __name__ == '__main__':
    main()
