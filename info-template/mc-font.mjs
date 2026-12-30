import fs from 'node:fs';
import path from 'node:path';
import { createCanvas, loadImage } from '@napi-rs/canvas';

export function parseHexRgb(hex) {
  if (Array.isArray(hex)) return hex;
  const clean = String(hex).replace(/^#/, '');
  const num = parseInt(clean, 16);
  return [(num >> 16) & 0xff, (num >> 8) & 0xff, num & 0xff];
}

export function mcShadowRgb([r, g, b]) {
  return [r >> 2, g >> 2, b >> 2];
}

function rgbCss([r, g, b], alpha = 1) {
  return alpha >= 1 ? `rgb(${r},${g},${b})` : `rgba(${r},${g},${b},${alpha})`;
}

/**
 * Interpola suavemente en un ciclo continuo, replicando PrismTextClient.kt.
 */
export function samplePrismCyclic(rgbColors, position) {
  if (!rgbColors.length) return [255, 255, 255];
  if (rgbColors.length === 1) return parseHexRgb(rgbColors[0]);
  const colors = rgbColors.map(parseHexRgb);
  const wrapped = position - Math.floor(position);
  const scaled = wrapped * colors.length;
  const idx = Math.max(0, Math.min(colors.length - 1, Math.floor(scaled)));
  const t = scaled - idx;
  const a = colors[idx];
  const b = colors[(idx + 1) % colors.length];
  return [
    Math.max(0, Math.min(255, Math.floor(a[0] + (b[0] - a[0]) * t))),
    Math.max(0, Math.min(255, Math.floor(a[1] + (b[1] - a[1]) * t))),
    Math.max(0, Math.min(255, Math.floor(a[2] + (b[2] - a[2]) * t))),
  ];
}

export async function loadMcFont(fontDir) {
  const defaultJson = JSON.parse(
    fs.readFileSync(path.join(fontDir, 'default.json'), 'utf8')
  );
  const spaceJson = JSON.parse(
    fs.readFileSync(path.join(fontDir, 'space.json'), 'utf8')
  );

  const glyphs = new Map();

  // Registrar espacios primero (respetando prioridad igual que minecraft:include/space)
  for (const provider of spaceJson.providers || []) {
    if (provider.type !== 'space' || !provider.advances) continue;
    for (const [ch, adv] of Object.entries(provider.advances)) {
      glyphs.set(ch, {
        pixels: [],
        advance: adv,
        ascent: 7,
        texScale: 1,
      });
    }
  }

  for (const provider of defaultJson.providers || []) {
    if (provider.type !== 'bitmap') continue;
    const fileName = path.basename(provider.file.replace(/^minecraft:/, ''));
    const imgPath = path.join(fontDir, fileName);
    if (!fs.existsSync(imgPath)) continue;

    const img = await loadImage(imgPath);
    const tmp = createCanvas(img.width, img.height);
    const tctx = tmp.getContext('2d');
    tctx.drawImage(img, 0, 0);
    const { data } = tctx.getImageData(0, 0, img.width, img.height);

    const rows = provider.chars.length;
    const cols = Array.from(provider.chars[0]).length;
    const cellW = img.width / cols;
    const cellH = img.height / rows;
    const height = provider.height ?? 8;
    const ascent = provider.ascent ?? 7;
    const texScale = height / cellH;

    for (let r = 0; r < rows; r++) {
      const rowChars = Array.from(provider.chars[r]);
      for (let c = 0; c < rowChars.length; c++) {
        const ch = rowChars[c];
        if (!ch || ch === '\u0000' || glyphs.has(ch)) continue;

        const startX = Math.floor(c * cellW);
        const startY = Math.floor(r * cellH);
        const endX = Math.floor((c + 1) * cellW);
        const endY = Math.floor((r + 1) * cellH);

        const pixels = [];
        let maxCol = -1;

        for (let py = startY; py < endY; py++) {
          for (let px = startX; px < endX; px++) {
            const idx = (py * img.width + px) * 4;
            const alpha = data[idx + 3];
            if (alpha > 0) {
              const dx = px - startX;
              const dy = py - startY;
              if (dx > maxCol) maxCol = dx;
              pixels.push({ dx, dy, alpha: alpha / 255 });
            }
          }
        }

        const advance =
          maxCol >= 0 ? Math.round((maxCol + 1) * texScale) + 1 : 4;

        glyphs.set(ch, {
          pixels,
          advance,
          ascent,
          texScale,
        });
      }
    }
  }

  return { glyphs };
}

function getGlyph(font, ch) {
  return (
    font.glyphs.get(ch) ||
    font.glyphs.get('?') || {
      pixels: [],
      advance: 4,
      ascent: 7,
      texScale: 1,
    }
  );
}

export function measureMcText(font, text, scale = 2, bold = false) {
  let width = 0;
  for (const ch of Array.from(text)) {
    const g = getGlyph(font, ch);
    width += (g.advance + (bold ? 1 : 0)) * scale;
  }
  return width;
}

export function wrapMcText(font, text, maxWidth, scale = 2, bold = false) {
  const words = text.split(' ');
  const lines = [];
  let current = '';

  for (const word of words) {
    const candidate = current ? `${current} ${word}` : word;
    if (measureMcText(font, candidate, scale, bold) <= maxWidth) {
      current = candidate;
    } else {
      if (current) lines.push(current);
      current = word;
    }
  }
  if (current) lines.push(current);
  return lines;
}

function drawGlyph(ctx, glyph, x, y, scale, rgb, bold = false, shadowRgb = null) {
  if (!glyph.pixels.length) return;
  const originY = y + (7 - glyph.ascent) * scale;
  const pxSize = Math.ceil(scale * glyph.texScale);
  const shRgb = shadowRgb ?? mcShadowRgb(rgb);

  // Sombra estilo Minecraft (+scale, +scale)
  ctx.fillStyle = rgbCss(shRgb);
  for (const p of glyph.pixels) {
    const px = x + p.dx * glyph.texScale * scale;
    const py = originY + p.dy * glyph.texScale * scale;
    ctx.fillRect(Math.round(px + scale), Math.round(py + scale), pxSize, pxSize);
    if (bold) {
      ctx.fillRect(
        Math.round(px + scale * 2),
        Math.round(py + scale),
        pxSize,
        pxSize
      );
    }
  }

  // Glifo principal
  ctx.fillStyle = rgbCss(rgb);
  for (const p of glyph.pixels) {
    const px = x + p.dx * glyph.texScale * scale;
    const py = originY + p.dy * glyph.texScale * scale;
    ctx.fillRect(Math.round(px), Math.round(py), pxSize, pxSize);
    if (bold) {
      ctx.fillRect(Math.round(px + scale), Math.round(py), pxSize, pxSize);
    }
  }
}

export function drawMcBitmapText(
  ctx,
  font,
  text,
  x,
  y,
  { scale = 2, color = '#ffffff', shadowColor = null, bold = false, align = 'left' } = {}
) {
  const rgb = parseHexRgb(color);
  const shRgb = shadowColor ? parseHexRgb(shadowColor) : mcShadowRgb(rgb);
  const totalW = measureMcText(font, text, scale, bold);
  let cursorX = x;
  if (align === 'center') cursorX = x - totalW / 2;
  else if (align === 'right') cursorX = x - totalW;

  for (const ch of Array.from(text)) {
    const g = getGlyph(font, ch);
    drawGlyph(ctx, g, cursorX, y, scale, rgb, bold, shRgb);
    cursorX += (g.advance + (bold ? 1 : 0)) * scale;
  }
}

export function drawMcRichLine(
  ctx,
  font,
  parts,
  centerX,
  y,
  { scale = 3, bold = false } = {}
) {
  const totalW = parts.reduce(
    (acc, p) => acc + measureMcText(font, p.text, scale, p.bold ?? bold),
    0
  );
  let cursorX = centerX - totalW / 2;
  for (const p of parts) {
    const useBold = p.bold ?? bold;
    drawMcBitmapText(ctx, font, p.text, cursorX, y, {
      scale,
      color: p.color ?? '#ffffff',
      shadowColor: p.shadowColor ?? null,
      bold: useBold,
      align: 'left',
    });
    cursorX += measureMcText(font, p.text, scale, useBold);
  }
}

export function drawMcPrismText(
  ctx,
  font,
  text,
  x,
  y,
  { scale = 3, colors, phaseOffset = 0, bold = true, align = 'left' } = {}
) {
  const chars = Array.from(text);
  const n = Math.max(1, chars.length);
  const totalW = measureMcText(font, text, scale, bold);
  let cursorX = x;
  if (align === 'center') cursorX = x - totalW / 2;
  else if (align === 'right') cursorX = x - totalW;

  for (let i = 0; i < chars.length; i++) {
    const ch = chars[i];
    const g = getGlyph(font, ch);
    const pos = i / n;
    const rgb = samplePrismCyclic(colors, pos - phaseOffset);
    drawGlyph(ctx, g, cursorX, y, scale, rgb, bold, mcShadowRgb(rgb));
    cursorX += (g.advance + (bold ? 1 : 0)) * scale;
  }
}
