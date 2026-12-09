import * as THREE from 'three';

function seededPixel(x: number, y: number, salt: number): number {
  let n = Math.imul(x + 37, 374761393) + Math.imul(y + 91, 668265263) + Math.imul(salt, 1442695041);
  n = (n ^ (n >>> 13)) >>> 0;
  n = Math.imul(n, 1274126177) >>> 0;
  return ((n ^ (n >>> 16)) >>> 0) / 4294967295;
}

function drawTile(
  ctx: CanvasRenderingContext2D,
  tileIdx: number,
  painter: (px: number, py: number, rand: number) => string,
) {
  const tx = (tileIdx % 16) * 16;
  const ty = Math.floor(tileIdx / 16) * 16;
  for (let py = 0; py < 16; py++) {
    for (let px = 0; px < 16; px++) {
      ctx.fillStyle = painter(px, py, seededPixel(px, py, tileIdx + 11));
      ctx.fillRect(tx + px, ty + py, 1, 1);
    }
  }
}

function shadeHex(hex: string, factor: number): string {
  const c = parseInt(hex.slice(1), 16);
  const r = Math.min(255, Math.max(0, Math.round(((c >> 16) & 255) * factor)));
  const g = Math.min(255, Math.max(0, Math.round(((c >> 8) & 255) * factor)));
  const b = Math.min(255, Math.max(0, Math.round((c & 255) * factor)));
  return `rgb(${r},${g},${b})`;
}

export function createProceduralAtlas(renderer: THREE.WebGLRenderer): {
  texture: THREE.CanvasTexture;
  dataUrl: string;
} {
  const canvas = document.createElement('canvas');
  canvas.width = 256;
  canvas.height = 256;
  const ctx = canvas.getContext('2d')!;
  ctx.fillStyle = '#000000';
  ctx.fillRect(0, 0, 256, 256);

  // 1: Bedrock
  drawTile(ctx, 1, (x, y, r) => shadeHex('#23262b', 0.72 + r * 0.45 + ((x ^ y) & 1) * 0.08));
  // 2: Stone
  drawTile(ctx, 2, (_x, y, r) => {
    const strata = (y % 4 === 0 && r > 0.55) ? 0.88 : 1.0;
    return shadeHex('#8c929a', (0.86 + r * 0.22) * strata);
  });
  // 3: DeepSlate
  drawTile(ctx, 3, (x, y, r) => {
    const band = ((x + y) % 5 === 0) ? 0.86 : 1.0;
    return shadeHex('#434954', (0.84 + r * 0.24) * band);
  });
  // 4: Dirt
  drawTile(ctx, 4, (_x, _y, r) => (r > 0.86 ? '#5e4028' : shadeHex('#7d5638', 0.85 + r * 0.28)));
  // 5: Turf Top (grayscale-ish bright green base for biome vertexColor tinting)
  drawTile(ctx, 5, (_x, _y, r) => shadeHex('#c8d4c2', 0.85 + r * 0.22));
  // 6: Turf Side (dirt base + top turf overhang)
  drawTile(ctx, 6, (_x, y, r) => {
    const edge = 3 + (r > 0.65 ? 1 : 0);
    if (y < edge) return shadeHex('#68a34f', 0.88 + r * 0.2);
    return shadeHex('#7d5638', 0.84 + r * 0.28);
  });
  // 7: Dry Sand
  drawTile(ctx, 7, (x, y, r) => {
    const ripple = Math.sin((x + y * 0.5) * 0.65) * 0.04;
    return shadeHex('#e5cf8e', 0.9 + r * 0.14 + ripple);
  });
  // 8: Sandstone Top
  drawTile(ctx, 8, (_x, _y, r) => shadeHex('#d4b172', 0.88 + r * 0.18));
  // 9: Sandstone Side
  drawTile(ctx, 9, (_x, y, r) => {
    const layer = y % 5 === 0 ? 0.85 : y % 3 === 0 ? 1.05 : 0.96;
    return shadeHex('#cfab6d', layer * (0.9 + r * 0.14));
  });
  // 10: Snowpack
  drawTile(ctx, 10, (_x, _y, r) => shadeHex('#f0f6fc', 0.92 + r * 0.08));
  // 11: Snow Side
  drawTile(ctx, 11, (_x, y, r) => (y < 4 + (r > 0.5 ? 1 : 0) ? '#eef5fc' : shadeHex('#7d5638', 0.84 + r * 0.25)));
  // 12: Glacial Ice
  drawTile(ctx, 12, (x, y, r) => {
    const glint = (x + y === 15 || x + y === 10) ? 1.15 : 1.0;
    return shadeHex('#8ccbf2', Math.min(1.12, (0.88 + r * 0.18) * glint));
  });
  // 13: Clay
  drawTile(ctx, 13, (_x, _y, r) => shadeHex('#9ba5b4', 0.88 + r * 0.18));
  // 14: Gravel
  drawTile(ctx, 14, (x, y, r) => {
    const pebble = ((x * 3 + y * 5) % 7 === 0) ? 1.18 : 0.85;
    return shadeHex('#7d7873', pebble * (0.85 + r * 0.22));
  });
  // 15: Water
  drawTile(ctx, 15, (x, y, r) => {
    const wave = Math.sin(x * 0.7 + y * 0.5) * 0.08;
    return shadeHex('#60b4f0', 0.9 + r * 0.12 + wave);
  });

  // 16: Oak Bark, 17: Oak Rings
  drawTile(ctx, 16, (x, _y, r) => shadeHex('#6b482b', (x % 3 === 0 ? 0.82 : 1.0) * (0.88 + r * 0.22)));
  drawTile(ctx, 17, (x, y, r) => {
    const d = Math.hypot(x - 7.5, y - 7.5);
    if (d > 6.5) return '#5c3c22';
    return shadeHex('#b88e5e', d % 2.4 < 1.1 ? 0.88 : 1.02 + r * 0.08);
  });
  // 18: Leaf Canopy (Oak/Acacia)
  drawTile(ctx, 18, (x, y, r) => {
    if ((x + y * 2) % 7 === 0 && r > 0.65) return '#56684f';
    return shadeHex('#cbd9c2', 0.78 + r * 0.34);
  });
  // 19: Pine Bark, 20: Pine Rings, 21: Pine Needles
  drawTile(ctx, 19, (x, _y, r) => shadeHex('#4f3522', (x % 4 === 0 ? 0.8 : 1.0) * (0.86 + r * 0.24)));
  drawTile(ctx, 20, (x, y, r) => (Math.hypot(x - 7.5, y - 7.5) > 6.5 ? '#422c1b' : shadeHex('#9e744b', 0.9 + r * 0.14)));
  drawTile(ctx, 21, (x, y, r) => shadeHex('#a8c4b0', ((x ^ y) & 1 ? 0.82 : 1.0) * (0.82 + r * 0.28)));
  // 22: Acacia Bark, 23: Acacia Rings
  drawTile(ctx, 22, (x, _y, r) => shadeHex('#6d5d4f', (x % 3 === 1 ? 0.85 : 1.02) * (0.88 + r * 0.18)));
  drawTile(ctx, 23, (x, y, r) => (Math.hypot(x - 7.5, y - 7.5) > 6.5 ? '#594b3f' : shadeHex('#c46d45', 0.9 + r * 0.14)));

  // Ore tiles (24..29) on stone/slate bases
  const drawOre = (idx: number, base: string, speck: string, glint: string) => {
    drawTile(ctx, idx, (x, y, r) => {
      const cluster = (x > 2 && x < 13 && y > 2 && y < 13) &&
        ((x + y * 3) % 5 === 0 || (x * 2 - y) % 7 === 0) && r > 0.38;
      if (cluster) return r > 0.78 ? glint : speck;
      return shadeHex(base, 0.86 + r * 0.22);
    });
  };
  drawOre(24, '#8c929a', '#222428', '#3c4048'); // Coal
  drawOre(25, '#8c929a', '#cf6e42', '#52b89b'); // Copper
  drawOre(26, '#8c929a', '#c9a48d', '#ebd2c1'); // Iron
  drawOre(27, '#8c929a', '#e8b62c', '#ffe878'); // Gold
  drawOre(28, '#434954', '#22d3ee', '#a5f3fc'); // Aetherite Crystal
  drawOre(29, '#434954', '#38bdf8', '#e0f2fe'); // Diamond

  // 30: Planks
  drawTile(ctx, 30, (x, y, r) => {
    const seam = y % 4 === 0 || (x === 8 && Math.floor(y / 4) % 2 === 0);
    return seam ? '#7a522d' : shadeHex('#b88752', 0.9 + r * 0.15);
  });
  // 31: Cobblestone
  drawTile(ctx, 31, (x, y, r) => {
    const mortar = (x % 5 === 0 && y % 4 < 3) || y % 4 === 0;
    return mortar ? '#575c63' : shadeHex('#828891', 0.84 + r * 0.25);
  });
  // 32: CraftBench Top
  drawTile(ctx, 32, (x, y, r) => {
    if (x === 0 || x === 15 || y === 0 || y === 15) return '#6b4523';
    if (x % 5 === 0 || y % 5 === 0) return '#784e29';
    return shadeHex('#c49058', 0.92 + r * 0.12);
  });
  // 33: CraftBench Side
  drawTile(ctx, 33, (x, y, r) => {
    if (y < 3) return '#6b4523';
    if ((x === 3 || x === 12) && y > 4) return '#59391c';
    return shadeHex('#a87643', 0.88 + r * 0.18);
  });
  // 34: AetherLantern
  drawTile(ctx, 34, (x, y, r) => {
    const frame = x <= 1 || x >= 14 || y <= 1 || y >= 14 || (x === 7 && (y <= 3 || y >= 12));
    if (frame) return '#39424e';
    const dist = Math.hypot(x - 7.5, y - 7.5);
    return dist < 3.5 ? '#c8fff8' : shadeHex('#2dd4bf', 0.9 + r * 0.18);
  });
  // 35: RuinBrick
  drawTile(ctx, 35, (x, y, r) => {
    const mortar = y % 4 === 0 || (x + Math.floor(y / 4) * 4) % 8 === 0;
    if (mortar) return '#4b524b';
    const moss = r > 0.84 ? '#5c7a4e' : '#737b73';
    return shadeHex(moss, 0.86 + r * 0.2);
  });
  // 36: Highland Emerald Ore
  drawOre(36, '#8c929a', '#16a34a', '#86efac');
  // 37: Terracotta
  drawTile(ctx, 37, (_x, y, r) => shadeHex('#c46f4e', (y % 4 === 0 ? 0.92 : 1.0) * (0.88 + r * 0.16)));
  // 38: Red Terracotta
  drawTile(ctx, 38, (_x, y, r) => shadeHex('#a84f34', (y % 3 === 0 ? 0.88 : 1.04) * (0.88 + r * 0.16)));
  // 39: Jungle Bark, 40: Jungle Rings, 41: Tropical Canopy
  drawTile(ctx, 39, (x, y, r) => shadeHex('#584930', ((x + y) % 5 === 0 ? 0.85 : 1.0) * (0.85 + r * 0.25)));
  drawTile(ctx, 40, (x, y, r) => (Math.hypot(x - 7.5, y - 7.5) > 6.5 ? '#453824' : shadeHex('#a8875a', 0.9 + r * 0.14)));
  drawTile(ctx, 41, (x, y, r) => ((x + y * 2) % 8 === 0 && r > 0.7 ? '#3d6e35' : shadeHex('#bad6a7', 0.8 + r * 0.3)));
  // 42: Framed Clear Glass (transparent cutout with crisp frame and glint)
  drawTile(ctx, 42, (x, y) => {
    if (x === 0 || x === 15 || y === 0 || y === 15) return '#5c6672';
    if ((x === 3 && y === 4) || (x === 4 && y === 3) || (x === 11 && y === 12)) return 'rgba(224,244,255,0.92)';
    return 'rgba(180,225,245,0.18)';
  });
  // 43: Smelter Top, 44: Smelter Hearth Front
  drawTile(ctx, 43, (x, y, r) => (x > 3 && x < 12 && y > 3 && y < 12 ? '#343840' : shadeHex('#737982', 0.88 + r * 0.18)));
  drawTile(ctx, 44, (x, y, r) => {
    if (x >= 4 && x <= 11 && y >= 7 && y <= 13) {
      return y >= 10 ? '#ff7b29' : '#262930';
    }
    return shadeHex('#6f7680', 0.86 + r * 0.2);
  });
  // 45: Settlement Paver
  drawTile(ctx, 45, (x, y, r) => {
    const seam = (x % 6 === 0 && y % 5 < 4) || y % 5 === 0;
    return seam ? '#6b604f' : shadeHex('#a8977c', 0.86 + r * 0.22);
  });
  // 46: Thatch Roof Shingles
  drawTile(ctx, 46, (x, y, r) => {
    const edge = y % 4 === 3;
    return edge ? '#8f6228' : shadeHex('#c99448', (x % 3 === 0 ? 0.9 : 1.0) * (0.88 + r * 0.18));
  });
  // 47: Golden Grain Crop
  drawTile(ctx, 47, (x, y, r) => {
    if (x % 3 === 0) return 'rgba(0,0,0,0)';
    if (y < 5) return shadeHex('#f2cc5a', 0.9 + r * 0.18);
    if (y < 12) return shadeHex('#d4a842', 0.85 + r * 0.2);
    return shadeHex('#6d993d', 0.85 + r * 0.2);
  });

  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.magFilter = THREE.NearestFilter;
  texture.minFilter = THREE.NearestMipmapLinearFilter;
  texture.generateMipmaps = true;
  texture.anisotropy = renderer.capabilities.getMaxAnisotropy();
  texture.needsUpdate = true;

  return { texture, dataUrl: canvas.toDataURL('image/png') };
}
