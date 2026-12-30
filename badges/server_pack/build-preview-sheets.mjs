import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';

const BASE = 'e:/desgraciamon mods/badges/server_pack';

// 5x7 crisp uppercase/digit/symbol bitmap font
const FONT = {
  'A': ['01110','10001','10001','11111','10001','10001','10001'],
  'B': ['11110','10001','10001','11110','10001','10001','11110'],
  'C': ['01110','10001','10000','10000','10000','10001','01110'],
  'D': ['11100','10010','10001','10001','10001','10010','11100'],
  'E': ['11111','10000','10000','11110','10000','10000','11111'],
  'F': ['11111','10000','10000','11110','10000','10000','10000'],
  'G': ['01110','10001','10000','10111','10001','10001','01110'],
  'H': ['10001','10001','10001','11111','10001','10001','10001'],
  'I': ['01110','00100','00100','00100','00100','00100','01110'],
  'J': ['00111','00010','00010','00010','10010','10010','01100'],
  'K': ['10001','10010','10100','11000','10100','10010','10001'],
  'L': ['10000','10000','10000','10000','10000','10000','11111'],
  'M': ['10001','11011','10101','10101','10001','10001','10001'],
  'N': ['10001','11001','10101','10011','10001','10001','10001'],
  'O': ['01110','10001','10001','10001','10001','10001','01110'],
  'P': ['11110','10001','10001','11110','10000','10000','10000'],
  'Q': ['01110','10001','10001','10001','10101','10010','01101'],
  'R': ['11110','10001','10001','11110','10100','10010','10001'],
  'S': ['01111','10000','10000','01110','00001','00001','11110'],
  'T': ['11111','00100','00100','00100','00100','00100','00100'],
  'U': ['10001','10001','10001','10001','10001','10001','01110'],
  'V': ['10001','10001','10001','10001','10001','01010','00100'],
  'W': ['10001','10001','10001','10101','10101','11011','10001'],
  'X': ['10001','10001','01010','00100','01010','10001','10001'],
  'Y': ['10001','10001','01010','00100','00100','00100','00100'],
  'Z': ['11111','00001','00010','00100','01000','10000','11111'],
  '0': ['01110','10001','10011','10101','11001','10001','01110'],
  '1': ['00100','01100','00100','00100','00100','00100','01110'],
  '2': ['01110','10001','00001','00110','01000','10000','11111'],
  '3': ['11110','00001','00001','01110','00001','00001','11110'],
  '4': ['00010','00110','01010','10010','11111','00010','00010'],
  '5': ['11111','10000','11110','00001','00001','10001','01110'],
  '6': ['01110','10000','10000','11110','10001','10001','01110'],
  '7': ['11111','00001','00010','00100','01000','01000','01000'],
  '8': ['01110','10001','10001','01110','10001','10001','01110'],
  '9': ['01110','10001','10001','01111','00001','00001','01110'],
  '_': ['00000','00000','00000','00000','00000','00000','11111'],
  '-': ['00000','00000','00000','11111','00000','00000','00000'],
  '/': ['00001','00010','00010','00100','01000','01000','10000'],
  ':': ['00000','00100','00100','00000','00100','00100','00000'],
  ' ': ['00000','00000','00000','00000','00000','00000','00000'],
  '>': ['10000','01000','00100','00010','00100','01000','10000'],
  '&': ['01100','10010','10100','01000','10101','10010','01101'],
};

// Minimal PNG encoder
const crcTable = new Uint32Array(256).map((_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(buf) {
  let c = 0xffffffff;
  for (const b of buf) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}
function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(td));
  return Buffer.concat([len, td, crc]);
}
function encodePNG(w, h, rgba) {
  const raw = Buffer.alloc((w * 4 + 1) * h);
  for (let y = 0; y < h; y++) {
    raw[y * (w * 4 + 1)] = 0;
    rgba.copy(raw, y * (w * 4 + 1) + 1, y * w * 4, (y + 1) * w * 4);
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(w, 0);
  ihdr.writeUInt32BE(h, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

function makeCanvas(w, h, bg) {
  const buf = Buffer.alloc(w * h * 4);
  for (let i = 0; i < w * h; i++) {
    buf[i * 4] = bg[0];
    buf[i * 4 + 1] = bg[1];
    buf[i * 4 + 2] = bg[2];
    buf[i * 4 + 3] = 255;
  }
  return { w, h, buf };
}
function fillRect(c, x, y, w, h, col) {
  for (let yy = Math.max(0, y); yy < Math.min(c.h, y + h); yy++) {
    for (let xx = Math.max(0, x); xx < Math.min(c.w, x + w); xx++) {
      const o = (yy * c.w + xx) * 4;
      c.buf[o] = col[0]; c.buf[o + 1] = col[1]; c.buf[o + 2] = col[2]; c.buf[o + 3] = 255;
    }
  }
}
function strokeRect(c, x, y, w, h, col) {
  fillRect(c, x, y, w, 1, col);
  fillRect(c, x, y + h - 1, w, 1, col);
  fillRect(c, x, y, 1, h, col);
  fillRect(c, x + w - 1, y, 1, h, col);
}
function drawText(c, text, x, y, scale, col, centerW = 0) {
  const s = text.toUpperCase();
  const tw = s.length * 6 * scale - scale;
  let ox = centerW ? x + Math.floor((centerW - tw) / 2) : x;
  for (const ch of s) {
    const g = FONT[ch] ?? FONT[' '];
    for (let r = 0; r < 7; r++) {
      for (let colIdx = 0; colIdx < 5; colIdx++) {
        if (g[r][colIdx] === '1') fillRect(c, ox + colIdx * scale, y + r * scale, scale, scale, col);
      }
    }
    ox += 6 * scale;
  }
}
const PAL = { '.': null, '#': [255, 255, 255], '+': [170, 170, 170] };
function drawGrid(c, grid, x, y, scale) {
  for (let r = 0; r < 8; r++) {
    for (let colIdx = 0; colIdx < 8; colIdx++) {
      const p = PAL[grid[r][colIdx]];
      if (p) fillRect(c, x + colIdx * scale, y + r * scale, scale, scale, p);
    }
  }
}

// Load JSON badges into a flat lookup
function loadFlat(jsonPath) {
  const d = JSON.parse(fs.readFileSync(jsonPath, 'utf8'));
  const map = new Map();
  for (const e of d.emojis) {
    if (Array.isArray(e.tiers)) {
      for (const t of e.tiers) map.set(`${e.name}_${t.tier}`, t.grid);
    } else {
      map.set(e.name, e.grid);
    }
  }
  return map;
}

const genMap = loadFlat(path.join(BASE, 'hitos_roles_gym_reg.json'));
const legMap = loadFlat(path.join(BASE, 'legendarios.json'));
const tipoMap = loadFlat(path.join(BASE, 'tipos_maestria.json'));

// 1. Copy all 96 validated 8x8 PNGs into mirror icons/ folder
const SUBFOLDER_MAP = {
  roles: ['admin', 'constructor'],
  hitos: ['first_team', 'first_millionaire', 'showdown_champ', 'collector'],
  gimnasios: ['gym_first', 'gym_kanto', 'gym_johto', 'gym_hoenn', 'gym_sinnoh'],
  regiones: ['region_kanto', 'region_johto', 'region_hoenn', 'region_sinnoh'],
  shinies: ['first_shiny', 'shiny_1', 'shiny_5', 'shiny_20', 'shiny_50', 'shiny_100'],
  legendarios: [...legMap.keys()],
  tipos: ['fire', 'water', ...tipoMap.keys()],
};

const iconsRoot = path.join(BASE, 'icons');
fs.mkdirSync(iconsRoot, { recursive: true });
let copied = 0;
for (const [sub, names] of Object.entries(SUBFOLDER_MAP)) {
  const dstDir = path.join(iconsRoot, sub);
  fs.mkdirSync(dstDir, { recursive: true });
  for (const name of names) {
    const srcDir = sub === 'legendarios' ? 'out_legendarios' : (sub === 'tipos' && name.includes('_') ? 'out_tipos' : 'out_general');
    fs.copyFileSync(path.join(BASE, srcDir, `${name}.png`), path.join(dstDir, `${name}.png`));
    copied++;
  }
}
console.log(`Copied ${copied} validated 8x8 PNGs to ${iconsRoot}`);

// Colors
const BG = [17, 20, 26];
const CARD = [27, 31, 40];
const BORDER = [50, 58, 74];
const TITLE_COL = [147, 197, 253];
const TEXT_COL = [226, 232, 240];
const SUB_COL = [148, 163, 184];

// Sheet 1: General & Shinies (23 badges in clean grouped grid)
{
  const groups = [
    { title: 'ROLES & HITOS', names: ['admin', 'constructor', 'first_team', 'first_millionaire', 'showdown_champ', 'collector'] },
    { title: 'GIMNASIOS & REGIONES', names: ['gym_first', 'gym_kanto', 'gym_johto', 'gym_hoenn', 'gym_sinnoh', 'region_kanto', 'region_johto', 'region_hoenn', 'region_sinnoh'] },
    { title: 'PIONEROS & COLECCION SHINY', names: ['fire', 'water', 'first_shiny', 'shiny_1', 'shiny_5', 'shiny_20', 'shiny_50', 'shiny_100'] },
  ];
  const cols = 6, cardW = 152, cardH = 128, gap = 14, pad = 24;
  // Compute height
  let totalH = pad + 32;
  for (const g of groups) {
    const rows = Math.ceil(g.names.length / cols);
    totalH += 26 + rows * (cardH + gap) + 14;
  }
  const W = pad * 2 + cols * cardW + (cols - 1) * gap;
  const c = makeCanvas(W, totalH, BG);
  drawText(c, 'DESGRACIAMON - ROLES / HITOS / GIMNASIOS / REGIONES / SHINIES (8X8)', pad, 14, 2, [255, 255, 255]);
  let curY = pad + 32;
  for (const g of groups) {
    drawText(c, g.title, pad, curY, 2, TITLE_COL);
    curY += 24;
    g.names.forEach((name, idx) => {
      const col = idx % cols, row = Math.floor(idx / cols);
      const x = pad + col * (cardW + gap);
      const y = curY + row * (cardH + gap);
      fillRect(c, x, y, cardW, cardH, CARD);
      strokeRect(c, x, y, cardW, cardH, BORDER);
      drawGrid(c, genMap.get(name), x + Math.floor((cardW - 80) / 2), y + 14, 10);
      drawText(c, name, x, y + 104, 1, TEXT_COL, cardW);
    });
    curY += Math.ceil(g.names.length / cols) * (cardH + gap) + 14;
  }
  fs.writeFileSync(path.join(BASE, 'preview_general_y_shinies.png'), encodePNG(c.w, c.h, c.buf));
}

// Sheet 2: Legendarios (19 badges in 5 cols x 4 rows)
{
  const names = [...legMap.keys()];
  const cols = 5, rows = Math.ceil(names.length / cols);
  const cardW = 176, cardH = 132, gap = 14, pad = 24;
  const W = pad * 2 + cols * cardW + (cols - 1) * gap;
  const H = pad * 2 + 34 + rows * (cardH + gap);
  const c = makeCanvas(W, H, BG);
  drawText(c, 'DESGRACIAMON - GRUPOS LEGENDARIOS (19 BADGES 8X8)', pad, 14, 2, [255, 255, 255]);
  const startY = pad + 34;
  names.forEach((name, idx) => {
    const col = idx % cols, row = Math.floor(idx / cols);
    const x = pad + col * (cardW + gap);
    const y = startY + row * (cardH + gap);
    fillRect(c, x, y, cardW, cardH, CARD);
    strokeRect(c, x, y, cardW, cardH, BORDER);
    drawGrid(c, legMap.get(name), x + Math.floor((cardW - 80) / 2), y + 14, 10);
    drawText(c, name, x, y + 106, 1, TEXT_COL, cardW);
  });
  fs.writeFileSync(path.join(BASE, 'preview_legendarios.png'), encodePNG(c.w, c.h, c.buf));
}

// Sheet 3: Maestria de Tipos (18 types x 3 tiers = 54 badges, 2 cols x 9 rows)
{
  const tipos = ['normal','fire','water','planta','electrico','hielo','lucha','veneno','tierra','volador','psiquico','bicho','roca','fantasma','dragon','siniestro','acero','hada'];
  const cols = 2, rows = 9, cardW = 420, cardH = 112, gap = 14, pad = 24;
  const W = pad * 2 + cols * cardW + gap;
  const H = pad * 2 + 36 + rows * (cardH + gap);
  const c = makeCanvas(W, H, BG);
  drawText(c, 'DESGRACIAMON - MAESTRIA DE TIPOS 25 / 50 / 100 (54 BADGES 8X8)', pad, 14, 2, [255, 255, 255]);
  const startY = pad + 36;
  tipos.forEach((t, idx) => {
    const col = Math.floor(idx / rows), row = idx % rows;
    const x = pad + col * (cardW + gap);
    const y = startY + row * (cardH + gap);
    fillRect(c, x, y, cardW, cardH, CARD);
    strokeRect(c, x, y, cardW, cardH, BORDER);
    drawText(c, t, x + 16, y + 48, 2, TITLE_COL);
    ['25', '50', '100'].forEach((tier, ti) => {
      const ix = x + 150 + ti * 88;
      const iy = y + 12;
      fillRect(c, ix - 4, iy - 4, 72, 72, [19, 22, 29]);
      drawGrid(c, tipoMap.get(`${t}_${tier}`), ix, iy, 8);
      drawText(c, tier, ix, iy + 74, 1, SUB_COL, 64);
      if (ti < 2) drawText(c, '>', ix + 72, iy + 28, 1, SUB_COL);
    });
  });
  fs.writeFileSync(path.join(BASE, 'preview_tipos_maestria.png'), encodePNG(c.w, c.h, c.buf));
}
console.log('Generated 3 labeled preview sheets!');
