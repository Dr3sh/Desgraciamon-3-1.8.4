import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';
import UPNG from 'upng-js';
import { createCanvas, loadImage } from '@napi-rs/canvas';
import {
  loadMcFont,
  measureMcText,
  wrapMcText,
  drawMcBitmapText,
  drawMcRichLine,
  drawMcPrismText,
} from './mc-font.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ASSETS_DIR = path.join(__dirname, 'assets');
const OUTPUT_DIR = path.join(__dirname, 'output');
const MC_FONT_DIR = path.join(ASSETS_DIR, 'mc-font');
const BADGES_DIR = path.join(ASSETS_DIR, 'badges');

const WIDTH = 1024;
const HEIGHT = 576;
const LOGO_WIDTH = 330;
const LOGO_TOP = 16;

const mcFont = await loadMcFont(MC_FONT_DIR);

async function drawBackground(ctx, { vignetteCenter = 0.3, vignetteEdge = 0.74, topDark = 0.45, midDark = 0.25, bottomDark = 0.65 } = {}) {
  const bg = await loadImage(path.join(ASSETS_DIR, 'bg.jpg'));
  const scale = Math.max(WIDTH / bg.width, HEIGHT / bg.height);
  const drawW = bg.width * scale;
  const drawH = bg.height * scale;
  ctx.drawImage(bg, (WIDTH - drawW) / 2, (HEIGHT - drawH) / 2, drawW, drawH);

  const radial = ctx.createRadialGradient(
    WIDTH / 2, HEIGHT / 2, WIDTH * 0.15,
    WIDTH / 2, HEIGHT / 2, WIDTH * 0.65
  );
  radial.addColorStop(0, `rgba(0, 0, 0, ${vignetteCenter})`);
  radial.addColorStop(1, `rgba(0, 0, 0, ${vignetteEdge})`);
  ctx.fillStyle = radial;
  ctx.fillRect(0, 0, WIDTH, HEIGHT);

  const linear = ctx.createLinearGradient(0, 0, 0, HEIGHT);
  linear.addColorStop(0, `rgba(0, 0, 0, ${topDark})`);
  linear.addColorStop(0.45, `rgba(0, 0, 0, ${midDark})`);
  linear.addColorStop(1, `rgba(0, 0, 0, ${bottomDark})`);
  ctx.fillStyle = linear;
  ctx.fillRect(0, 0, WIDTH, HEIGHT);
}

async function renderBaseLayer(slideTitleParts, blocks) {
  const canvas = createCanvas(WIDTH, HEIGHT);
  const ctx = canvas.getContext('2d');

  await drawBackground(ctx);

  // Título de la slide bajo el logo
  drawMcRichLine(
    ctx,
    mcFont,
    slideTitleParts.map((p) => ({
      text: p.text,
      color: p.accent ? '#2e9bff' : '#ffffff',
      shadowColor: p.accent ? '#092442' : '#1b1b1b',
      bold: false,
    })),
    WIDTH / 2,
    108,
    { scale: 3 }
  );

  // Medir bloques para centrarlos verticalmente bajo el título
  const TITLE_SCALE = 2;
  const BODY_SCALE = 2;
  const TITLE_LINE_H = 24;
  const BODY_LINE_H = 22;
  const TITLE_BODY_GAP = 10;
  const BLOCK_GAP = 36;
  const MAX_WIDTH = 720;

  const layout = blocks.map((b) => {
    const titleLines = wrapMcText(mcFont, b.title, MAX_WIDTH + 100, TITLE_SCALE, true);
    const bodyLines = wrapMcText(mcFont, b.body, MAX_WIDTH, BODY_SCALE, false);
    const height =
      titleLines.length * TITLE_LINE_H +
      TITLE_BODY_GAP +
      bodyLines.length * BODY_LINE_H;
    return { titleLines, bodyLines, height };
  });

  const totalHeight =
    layout.reduce((acc, item) => acc + item.height, 0) +
    BLOCK_GAP * (layout.length - 1);

  const areaTop = 152;
  const areaBottom = HEIGHT - 76;
  let cursorY = Math.round(areaTop + (areaBottom - areaTop - totalHeight) / 2);

  for (const item of layout) {
    for (const line of item.titleLines) {
      drawMcBitmapText(ctx, mcFont, line, WIDTH / 2, cursorY, {
        scale: TITLE_SCALE,
        color: '#2e9bff',
        shadowColor: '#092442',
        bold: true,
        align: 'center',
      });
      cursorY += TITLE_LINE_H;
    }

    cursorY += TITLE_BODY_GAP;

    for (const line of item.bodyLines) {
      drawMcBitmapText(ctx, mcFont, line, WIDTH / 2, cursorY, {
        scale: BODY_SCALE,
        color: '#ffffff',
        shadowColor: '#1b1b1b',
        bold: false,
        align: 'center',
      });
      cursorY += BODY_LINE_H;
    }

    cursorY += BLOCK_GAP;
  }

  return canvas;
}

function drawPixelIcon(ctx, type, x, y, size) {
  const checkGrid = [
    '.........',
    '........#',
    '.......##',
    '......##.',
    '.#...##..',
    '.##.##...',
    '..###....',
    '...#.....',
    '.........',
  ];
  const crossGrid = [
    '.........',
    '.#.....#.',
    '.##...##.',
    '..##.##..',
    '...###...',
    '..##.##..',
    '.##...##.',
    '.#.....#.',
    '.........',
  ];
  const grid = type === 'check' ? checkGrid : crossGrid;
  const fill = type === 'check' ? '#55ff55' : '#ff5555';
  const shadow = type === 'check' ? '#153f15' : '#3f1515';
  const cell = size / 9;

  for (let row = 0; row < 9; row++) {
    for (let col = 0; col < 9; col++) {
      if (grid[row][col] === '#') {
        ctx.fillStyle = shadow;
        ctx.fillRect(Math.round(x + col * cell + 2), Math.round(y + row * cell + 2), Math.ceil(cell), Math.ceil(cell));
      }
    }
  }
  for (let row = 0; row < 9; row++) {
    for (let col = 0; col < 9; col++) {
      if (grid[row][col] === '#') {
        ctx.fillStyle = fill;
        ctx.fillRect(Math.round(x + col * cell), Math.round(y + row * cell), Math.ceil(cell), Math.ceil(cell));
      }
    }
  }
}

async function renderPokeSnackLayer() {
  const canvas = createCanvas(WIDTH, HEIGHT);
  const ctx = canvas.getContext('2d');

  await drawBackground(ctx, { vignetteCenter: 0.34, vignetteEdge: 0.78, topDark: 0.45, midDark: 0.25, bottomDark: 0.68 });

  // Título de la slide bajo el logo
  drawMcRichLine(
    ctx,
    mcFont,
    [
      { text: 'Votación: ', color: '#ffffff', shadowColor: '#1b1b1b' },
      { text: 'Poké Snack', color: '#2e9bff', shadowColor: '#092442' },
      { text: ' y Legendarios', color: '#ffffff', shadowColor: '#1b1b1b' },
    ],
    WIDTH / 2,
    96,
    { scale: 3 }
  );

  // Sprite del Poké Snack base centrado (pixel art nítido)
  const snackImg = await loadImage(path.join(ASSETS_DIR, 'poke_snack.png'));
  const snackSize = 72;
  const snackX = Math.round((WIDTH - snackSize) / 2);
  const snackY = 132;
  ctx.save();
  ctx.imageSmoothingEnabled = false;
  ctx.shadowColor = 'rgba(0, 0, 0, 0.75)';
  ctx.shadowBlur = 10;
  ctx.shadowOffsetY = 4;
  ctx.drawImage(snackImg, snackX, snackY, snackSize, snackSize);
  ctx.restore();

  const paragraphs = [
    'Como ya casi no quedan legendarios de estructura, ahora solo van quedando los de spawn natural, que tienen una probabilidad súper baja.',
    'A día de hoy los Poké Snack no boostean el spawn rate de los legendarios, así que el porcentaje para que salgan siempre es el mismo.',
    'Deben votar si a partir del día 28 activamos que los Poké Snack puedan subir la probabilidad de que te salga un legendario.',
  ];

  const BODY_SCALE = 2;
  const BODY_LINE_H = 22;
  const PARA_GAP = 14;
  const MAX_WIDTH = 780;

  let cursorY = 220;
  for (const para of paragraphs) {
    const lines = wrapMcText(mcFont, para, MAX_WIDTH, BODY_SCALE, false);
    for (const line of lines) {
      drawMcBitmapText(ctx, mcFont, line, WIDTH / 2, cursorY, {
        scale: BODY_SCALE,
        color: '#ffffff',
        shadowColor: '#1b1b1b',
        bold: false,
        align: 'center',
      });
      cursorY += BODY_LINE_H;
    }
    cursorY += PARA_GAP;
  }

  // Opciones de votación abajo
  const voteY = Math.max(cursorY + 10, 412);
  const iconSize = 42;
  const leftCenterX = WIDTH / 2 - 185;
  const rightCenterX = WIDTH / 2 + 185;

  drawPixelIcon(ctx, 'check', leftCenterX - iconSize / 2, voteY, iconSize);
  drawMcBitmapText(ctx, mcFont, 'Sí, estoy de acuerdo', leftCenterX, voteY + iconSize + 10, {
    scale: 2,
    color: '#55ff55',
    shadowColor: '#153f15',
    bold: false,
    align: 'center',
  });

  drawPixelIcon(ctx, 'cross', rightCenterX - iconSize / 2, voteY, iconSize);
  drawMcBitmapText(ctx, mcFont, 'No estoy de acuerdo', rightCenterX, voteY + iconSize + 10, {
    scale: 2,
    color: '#ff5555',
    shadowColor: '#3f1515',
    bold: false,
    align: 'center',
  });

  // Nota pequeña al final
  drawMcBitmapText(
    ctx,
    mcFont,
    'La votación no se va a cerrar hasta que 8 jugadores voten (jeide no cuenta)',
    WIDTH / 2,
    532,
    {
      scale: 2,
      color: '#bdbdbd',
      shadowColor: '#111111',
      bold: false,
      align: 'center',
    }
  );

  return canvas;
}

async function prepareEndKantoSlide() {
  const baseCanvas = createCanvas(WIDTH, HEIGHT);
  const ctx = baseCanvas.getContext('2d');

  await drawBackground(ctx, { vignetteCenter: 0.34, vignetteEdge: 0.78, topDark: 0.45, midDark: 0.25, bottomDark: 0.68 });

  // 1. Título de la slide (y = 96, scale = 3, bold)
  drawMcRichLine(
    ctx,
    mcFont,
    [
      { text: 'Apertura del ', color: '#ffffff', bold: true },
      { text: 'End', color: '#2e9bff', bold: true },
      { text: ' y Liga de ', color: '#ffffff', bold: true },
      { text: 'Kanto', color: '#2e9bff', bold: true },
    ],
    WIDTH / 2,
    96,
    { scale: 3, bold: true }
  );

  // 2. Subtítulo fecha/hora (y = 132, scale = 2, bold, #2e9bff)
  drawMcBitmapText(ctx, mcFont, '20 de diciembre - 2:00 PM (Hora Venezuela)', WIDTH / 2, 132, {
    scale: 2,
    color: '#2e9bff',
    bold: true,
    align: 'center',
  });

  // 3. Texto explicativo centrado (y = 168, scale = 2, #ffffff)
  const paragraphs = [
    'Este 20 de diciembre a las 2:00 PM (hora Venezuela) abre el End. Desde ese mismo día ya pueden buscar la Liga Pokémon de Kanto e intentar superarla.',
    'Las 3 insignias de Campeón de Kanto se entregarán según el orden en que consigan el logro "Champion of Kanto":',
  ];

  const BODY_SCALE = 2;
  const BODY_LINE_H = 26;
  const PARA_GAP = 12;
  const MAX_WIDTH = 820;

  let cursorY = 168;
  for (const para of paragraphs) {
    const lines = wrapMcText(mcFont, para, MAX_WIDTH, BODY_SCALE, false);
    for (const line of lines) {
      drawMcBitmapText(ctx, mcFont, line, WIDTH / 2, cursorY, {
        scale: BODY_SCALE,
        color: '#ffffff',
        bold: false,
        align: 'center',
      });
      cursorY += BODY_LINE_H;
    }
    cursorY += PARA_GAP;
  }

  // 4. Lista vertical centrada de las 3 insignias (trofeos estáticos en baseCanvas, texto prism animado por frame)
  const badges = [
    {
      file: 'liga_kanto_1_hd.png',
      label: '1° Campeón de Kanto',
      colors: ['#EF4444', '#F59E0B', '#FDE047'],
    },
    {
      file: 'liga_kanto_2_hd.png',
      label: '2° Campeón de Kanto',
      colors: ['#E2E8F0', '#F87171'],
    },
    {
      file: 'liga_kanto_3_hd.png',
      label: '3° Campeón de Kanto',
      colors: ['#B45309', '#DC2626'],
    },
  ];

  const BADGE_SIZE = 46;
  const BADGE_TEXT_GAP = 18;
  const LABEL_SCALE = 3;
  const ROW_STEP = 60;
  const startY = Math.max(cursorY + 18, 330);

  const maxLabelWidth = Math.max(
    ...badges.map((b) => measureMcText(mcFont, b.label, LABEL_SCALE, true))
  );
  const blockWidth = BADGE_SIZE + BADGE_TEXT_GAP + maxLabelWidth;
  const badgeX = Math.round((WIDTH - blockWidth) / 2);
  const textX = badgeX + BADGE_SIZE + BADGE_TEXT_GAP;

  const badgeRows = [];
  for (let idx = 0; idx < badges.length; idx++) {
    const b = badges[idx];
    const rowY = startY + idx * ROW_STEP;
    const textY = rowY + Math.round((BADGE_SIZE - 24) / 2);

    const img = await loadImage(path.join(BADGES_DIR, b.file));
    ctx.save();
    ctx.imageSmoothingEnabled = false;
    ctx.shadowColor = 'rgba(0, 0, 0, 0.75)';
    ctx.shadowBlur = 8;
    ctx.shadowOffsetY = 3;
    ctx.drawImage(img, badgeX, rowY, BADGE_SIZE, BADGE_SIZE);
    ctx.restore();

    badgeRows.push({
      label: b.label,
      colors: b.colors,
      textX,
      textY,
    });
  }

  const frameCanvas = createCanvas(WIDTH, HEIGHT);
  const frameCtx = frameCanvas.getContext('2d');

  return {
    renderFrame(frameIndex, totalFrames) {
      frameCtx.drawImage(baseCanvas, 0, 0);
      const phaseOffset = frameIndex / totalFrames;
      for (const row of badgeRows) {
        drawMcPrismText(frameCtx, mcFont, row.label, row.textX, row.textY, {
          scale: LABEL_SCALE,
          colors: row.colors,
          phaseOffset,
          bold: true,
          align: 'left',
        });
      }
      return frameCanvas.data();
    },
  };
}

async function prepareXpX3Slide() {
  const baseCanvas = createCanvas(WIDTH, HEIGHT);
  const ctx = baseCanvas.getContext('2d');

  await drawBackground(ctx, { vignetteCenter: 0.32, vignetteEdge: 0.76, topDark: 0.45, midDark: 0.25, bottomDark: 0.68 });

  // 1. Título de la slide bajo el logo
  drawMcRichLine(
    ctx,
    mcFont,
    [
      { text: 'Multiplicador de ', color: '#ffffff', bold: true },
      { text: 'XP x3', color: '#2e9bff', bold: true },
    ],
    WIDTH / 2,
    108,
    { scale: 3, bold: true }
  );

  // 2. Subtítulo con la fecha
  drawMcBitmapText(ctx, mcFont, 'A partir de mañana martes 22 de diciembre', WIDTH / 2, 150, {
    scale: 2,
    color: '#2e9bff',
    bold: true,
    align: 'center',
  });

  // 3. Párrafos explicativos centrados
  const paragraphs = [
    'Todos los jugadores van a contar con un multiplicador de XP x3 activo para todos sus Pokémon.',
    'Aplica tanto en combates salvajes como en combates contra entrenadores.',
  ];

  const BODY_SCALE = 2;
  const BODY_LINE_H = 26;
  const PARA_GAP = 16;
  const MAX_WIDTH = 740;

  let cursorY = 304;
  for (const para of paragraphs) {
    const lines = wrapMcText(mcFont, para, MAX_WIDTH, BODY_SCALE, false);
    for (const line of lines) {
      drawMcBitmapText(ctx, mcFont, line, WIDTH / 2, cursorY, {
        scale: BODY_SCALE,
        color: '#ffffff',
        bold: false,
        align: 'center',
      });
      cursorY += BODY_LINE_H;
    }
    cursorY += PARA_GAP;
  }

  const frameCanvas = createCanvas(WIDTH, HEIGHT);
  const frameCtx = frameCanvas.getContext('2d');

  return {
    renderFrame(frameIndex, totalFrames) {
      frameCtx.drawImage(baseCanvas, 0, 0);
      const phaseOffset = frameIndex / totalFrames;
      drawMcPrismText(frameCtx, mcFont, 'XP x3', WIDTH / 2, 212, {
        scale: 6,
        colors: ['#55ff55', '#2e9bff', '#fde047'],
        phaseOffset,
        bold: true,
        align: 'center',
      });
      return frameCanvas.data();
    },
  };
}

async function prepareXpX3ActivoSlide() {
  const baseCanvas = createCanvas(WIDTH, HEIGHT);
  const ctx = baseCanvas.getContext('2d');

  await drawBackground(ctx, { vignetteCenter: 0.32, vignetteEdge: 0.76, topDark: 0.45, midDark: 0.25, bottomDark: 0.68 });

  // 1. Título de la slide bajo el logo
  drawMcRichLine(
    ctx,
    mcFont,
    [
      { text: 'Multiplicador de ', color: '#ffffff', bold: true },
      { text: 'XP x3', color: '#2e9bff', bold: true },
    ],
    WIDTH / 2,
    108,
    { scale: 3, bold: true }
  );

  // 2. Subtítulo indicando que ya está activo
  drawMcBitmapText(ctx, mcFont, 'Ya está activo en el servidor', WIDTH / 2, 150, {
    scale: 2,
    color: '#55ff55',
    bold: true,
    align: 'center',
  });

  // 3. Párrafos explicativos centrados
  const paragraphs = [
    'El multiplicador de XP x3 ya está activo para todos los jugadores y aplica para todos sus Pokémon.',
    'Funciona tanto en combates salvajes como contra entrenadores.',
  ];

  const BODY_SCALE = 2;
  const BODY_LINE_H = 26;
  const PARA_GAP = 16;
  const MAX_WIDTH = 780;

  let cursorY = 308;
  for (const para of paragraphs) {
    const lines = wrapMcText(mcFont, para, MAX_WIDTH, BODY_SCALE, false);
    for (const line of lines) {
      drawMcBitmapText(ctx, mcFont, line, WIDTH / 2, cursorY, {
        scale: BODY_SCALE,
        color: '#ffffff',
        bold: false,
        align: 'center',
      });
      cursorY += BODY_LINE_H;
    }
    cursorY += PARA_GAP;
  }

  const frameCanvas = createCanvas(WIDTH, HEIGHT);
  const frameCtx = frameCanvas.getContext('2d');

  return {
    renderFrame(frameIndex, totalFrames) {
      frameCtx.drawImage(baseCanvas, 0, 0);
      const phaseOffset = frameIndex / totalFrames;
      drawMcPrismText(frameCtx, mcFont, 'XP x3', WIDTH / 2, 212, {
        scale: 6,
        colors: ['#55ff55', '#2e9bff', '#fde047'],
        phaseOffset,
        bold: true,
        align: 'center',
      });
      return frameCanvas.data();
    },
  };
}

async function renderAntwinkSlide() {
  const canvas = createCanvas(WIDTH, HEIGHT);
  const ctx = canvas.getContext('2d');

  await drawBackground(ctx, { vignetteCenter: 0.30, vignetteEdge: 0.74, topDark: 0.45, midDark: 0.25, bottomDark: 0.65 });

  // Título grande bajo el logo
  drawMcRichLine(
    ctx,
    mcFont,
    [
      { text: 'Tienda de ', color: '#ffffff', bold: true },
      { text: 'Antwink', color: '#2e9bff', bold: true },
    ],
    WIDTH / 2,
    126,
    { scale: 4, bold: true }
  );

  // Subtítulo grande
  drawMcBitmapText(ctx, mcFont, 'Nuevo servicio por teléfono', WIDTH / 2, 206, {
    scale: 3,
    color: '#2e9bff',
    bold: true,
    align: 'center',
  });

  // Cuerpo grande y centrado para llenar mejor el espacio
  const body =
    'Gracias al dinero recaudado vendiendo bloques, Antwink expandió su tienda y ahora también los vende por teléfono con entrega inmediata.';

  const BODY_SCALE = 3;
  const BODY_LINE_H = 42;
  const MAX_WIDTH = 860;
  const lines = wrapMcText(mcFont, body, MAX_WIDTH, BODY_SCALE, false);

  const bodyTotalH = lines.length * BODY_LINE_H;
  let cursorY = Math.round(270 + (HEIGHT - 310 - bodyTotalH) / 2);

  for (const line of lines) {
    drawMcBitmapText(ctx, mcFont, line, WIDTH / 2, cursorY, {
      scale: BODY_SCALE,
      color: '#ffffff',
      shadowColor: '#1b1b1b',
      bold: false,
      align: 'center',
    });
    cursorY += BODY_LINE_H;
  }

  return canvas;
}

const SLIDES = {
  apertura: {
    outputName: 'apertura.webp',
    titleParts: [
      { text: 'Cronograma ', accent: false },
      { text: 'Desgraciamon 3', accent: true },
      { text: ' (1 de diciembre)', accent: false },
    ],
    blocks: [
      {
        title: '6:00 PM - Charla pre-apertura (Opcional)',
        body: 'Vamos a estar en llamada un rato como sala de espera antes de abrir. Repasamos cómo funcionan algunos sistemas, las reglas básicas y cualquier duda que tengas. Únete a la llamada si quieres y puedes.',
      },
      {
        title: '7:00 PM - Apertura del servidor',
        body: 'La hora oficial de inicio. Abrimos el servidor para que ya puedas entrar y arrancar tu aventura con todos.',
      },
    ],
  },
  eventos: {
    outputName: 'eventos.webp',
    titleParts: [
      { text: 'Sistema de ', accent: false },
      { text: 'Eventos', accent: true },
    ],
    blocks: [
      {
        title: '¿Cómo funcionan?',
        body: 'Cada día aparecen eventos por tiempo limitado (normalmente son 2 al día). Son misiones especiales generadas de forma procedural y divididas por dificultad, así que nunca sabes qué reto va a tocar.',
      },
      {
        title: 'Tipos y recompensas',
        body: 'Algunos los puede completar todo el mundo, otros tienen cupos limitados y otros son para el primero en lograrlo. Todos dan dinero y objetos según la dificultad y tu posición si hay varios puestos.',
      },
    ],
  },
  pokesnack: {
    outputName: 'pokesnack.webp',
    customRender: () => renderPokeSnackLayer(),
  },
  end_kanto: {
    outputName: 'apertura_end_kanto.webp',
    prepareAnimated: () => prepareEndKantoSlide(),
  },
  xp_x3: {
    outputName: 'multiplicador_xp_x3.webp',
    prepareAnimated: () => prepareXpX3Slide(),
  },
  xp_x3_activo: {
    outputName: 'xp_x3_activo.webp',
    prepareAnimated: () => prepareXpX3ActivoSlide(),
  },
  antwink: {
    outputName: 'antwink_tienda.webp',
    customRender: () => renderAntwinkSlide(),
  },
};

const slideKey = process.argv[2] || 'end_kanto';
const activeSlide = SLIDES[slideKey];
if (!activeSlide) {
  console.error(`Slide desconocida: ${slideKey}. Opciones: ${Object.keys(SLIDES).join(', ')}`);
  process.exit(1);
}

async function buildAnimatedWebp() {
  fs.mkdirSync(OUTPUT_DIR, { recursive: true });

  console.log(`Generando capa base (${slideKey})...`);
  let animatedSlide = null;
  let staticBaseRaw = null;

  if (activeSlide.prepareAnimated) {
    animatedSlide = await activeSlide.prepareAnimated();
  } else {
    const baseCanvas = activeSlide.customRender
      ? await activeSlide.customRender()
      : await renderBaseLayer(activeSlide.titleParts, activeSlide.blocks);
    staticBaseRaw = Buffer.from(baseCanvas.data());
  }

  console.log('Decodificando d3animated.apng...');
  const apngBuf = fs.readFileSync(path.join(ASSETS_DIR, 'd3animated.apng'));
  const decoded = UPNG.decode(apngBuf);
  const rgbaFrames = UPNG.toRGBA8(decoded);
  const delays = decoded.frames.map((f) => Math.max(20, f.delay || 33));

  const logoHeight = Math.round((decoded.height / decoded.width) * LOGO_WIDTH);
  const logoLeft = Math.round((WIDTH - LOGO_WIDTH) / 2);

  console.log(`Procesando ${rgbaFrames.length} frames (${WIDTH}x${HEIGHT})...`);
  const compositedFrames = [];

  for (let i = 0; i < rgbaFrames.length; i++) {
    const rawFrame = Buffer.from(rgbaFrames[i]);
    const resizedLogo = await sharp(rawFrame, {
      raw: { width: decoded.width, height: decoded.height, channels: 4 },
    })
      .resize(LOGO_WIDTH, logoHeight, { kernel: 'lanczos3' })
      .png()
      .toBuffer();

    const frameBase = animatedSlide
      ? Buffer.from(animatedSlide.renderFrame(i, rgbaFrames.length))
      : staticBaseRaw;

    const frameRaw = await sharp(frameBase, {
      raw: { width: WIDTH, height: HEIGHT, channels: 4 },
    })
      .composite([{ input: resizedLogo, left: logoLeft, top: LOGO_TOP }])
      .ensureAlpha()
      .raw()
      .toBuffer();

    compositedFrames.push(frameRaw);
  }

  const stacked = Buffer.concat(compositedFrames);
  const outPath = path.join(OUTPUT_DIR, activeSlide.outputName);

  await sharp(stacked, {
    raw: {
      width: WIDTH,
      height: HEIGHT * compositedFrames.length,
      channels: 4,
      pageHeight: HEIGHT,
    },
  })
    .webp({
      quality: 85,
      effort: 4,
      loop: 0,
      delay: delays,
    })
    .toFile(outPath);

  const stats = fs.statSync(outPath);
  console.log(`Listo: ${outPath} (${(stats.size / 1024).toFixed(1)} KB)`);
}

buildAnimatedWebp().catch((err) => {
  console.error(err);
  process.exit(1);
});
