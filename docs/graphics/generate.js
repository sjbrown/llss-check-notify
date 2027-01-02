// Draws every LineupWatch graphic from the same helmet and goggles.
// Run "npm install" and "npm run generate" after changing anything here.
const RES = '../../app/src/main/res/drawable/';

// ---------- Shapes, on a 96 x 96 canvas ----------
const oval = (x, y, rx, ry) => `M${x - rx} ${y}a${rx} ${ry} 0 1 0 ${2 * rx} 0a${rx} ${ry} 0 1 0 ${-2 * rx} 0z`;
const box = (x, y, w, h, r) =>
  `M${x + r} ${y}h${w - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${h - 2 * r}a${r} ${r} 0 0 1 ${-r} ${r}h${2 * r - w}a${r} ${r} 0 0 1 ${-r} ${-r}v${2 * r - h}a${r} ${r} 0 0 1 ${r} ${-r}z`;

const HELMET = 'M48 4C24 4 10 22 10 48V70C10 78 15 84 23 84H73C81 84 86 78 86 70V48C86 22 72 4 48 4z';
const EMPTY_HELMET = 'M48 4C24 4 10 22 10 48V72C10 80 15 86 23 86H25C29 86 31 84 32 81C34 77 40 75 48 75C56 75 62 77 64 81C65 84 67 86 71 86H73C81 86 86 80 86 72V48C86 22 72 4 48 4z';
const FACE = 'M24 54H72V71C72 85 62 93 48 93C34 93 24 85 24 71z';
const INSIDE = 'M24 54H72V80C72 84 66 85 64 81C62 77 56 75 48 75C40 75 34 77 32 81C30 85 24 84 24 80z';
const VENTS = 'M21 35C22 27 25 21 29 17C32 18 32 21 30.5 24C28 28 26 32 25.5 36C24 38 21 38 21 35zM75 35C74 27 71 21 67 17C64 18 64 21 65.5 24C68 28 70 32 70.5 36C72 38 75 38 75 35z';
const STRAP = 'M10 53H86V66H10z';
const lens = grow => box(17 - grow, 47 - grow, 62 + 2 * grow, 25 + 2 * grow, 11 + grow);
const GLARE = 'M27 68L37 51H44L34 68zM39 68L49 51H52L42 68z';

// Canada's 11-point leaf, from flag-icons (MIT).
const LEAF = 'M326.2 374l-3-59.7a6.6 6.6 0 0 1 7.6-6.8l59.5 10.4-8-22.1a5 5 0 0 1 1.3-5l65.2-52.8-14.8-7a4.5 4.5 0 0 1-2.4-5.5l13-39.6-37.6 8a4.5 4.5 0 0 1-5-2.6l-7.3-17.1-29.3 31.4a4.5 4.5 0 0 1-7.7-4l14.1-72.8-22.6 13.1a4.5 4.5 0 0 1-6.3-1.9L320 95l-23 45.1a4.5 4.5 0 0 1-6.3 2l-22.6-13.2 14.1 72.9a4.5 4.5 0 0 1-7.7 3.9l-29.3-31.4-7.2 17a4.5 4.5 0 0 1-5 2.7l-37.6-8 12.9 39.6a4.5 4.5 0 0 1-2.4 5.5l-14.7 6.9 65.2 52.7a5 5 0 0 1 1.4 5l-8 22.2 59.4-10.4a6.6 6.6 0 0 1 7.7 6.8l-3.1 59.7z';
// From Roboto Black (SIL Open Font License), 100 units tall and centered on 0,0.
const QUESTION = 'M8.6 18.2H-10.7Q-10.7 12.3 -9.8 7.8Q-9 3.2 -6.9 -0.4Q-4.8 -4 -1.2 -7.1Q1.9 -9.7 4.2 -12.2Q6.5 -14.6 7.7 -17.1Q8.9 -19.6 8.9 -22.4Q8.9 -25.9 7.9 -28.1Q7 -30.3 5 -31.4Q3.1 -32.5 0.2 -32.5Q-2.1 -32.5 -4.2 -31.4Q-6.2 -30.2 -7.5 -27.9Q-8.8 -25.5 -8.9 -21.6H-31.7Q-31.5 -31.6 -27.2 -37.9Q-23 -44.2 -15.8 -47.1Q-8.6 -50 0.2 -50Q10 -50 17.1 -47Q24.2 -44 27.9 -38Q31.7 -32.1 31.7 -23.4Q31.7 -17.6 29.5 -13.3Q27.3 -9.1 23.7 -5.4Q20 -1.7 15.5 2.4Q11.6 5.8 10.2 9.4Q8.8 12.9 8.6 18.2ZM-13.4 38.6Q-13.4 33.8 -9.9 30.5Q-6.4 27.3 -0.8 27.3Q4.7 27.3 8.2 30.5Q11.7 33.8 11.7 38.6Q11.7 43.5 8.2 46.7Q4.7 50 -0.8 50Q-6.4 50 -9.9 46.7Q-13.4 43.5 -13.4 38.6Z';

/** Scales and moves a path. Handles M, L, H, V, Q, C and Z, and relative l, a, h, v and z. */
function place(path, scale, dx, dy) {
  const n = v => String(Math.round(v * 100) / 100);
  return path.replace(/([a-zA-Z])([^a-zA-Z]*)/g, (_, c, args) => {
    const v = (args.match(/-?(?:\d+\.?\d*|\.\d+)/g) || []).map(Number);
    if (c === 'a') return c + v.map((x, i) => [2, 3, 4].includes(i % 7) ? x : n(x * scale)).join(' ');
    if (c === 'H') return c + v.map(x => n(x * scale + dx)).join(' ');
    if (c === 'V') return c + v.map(x => n(x * scale + dy)).join(' ');
    const absolute = c === c.toUpperCase();
    return c + v.map((x, i) => n(x * scale + (absolute ? (i % 2 ? dy : dx) : 0))).join(' ');
  });
}

// Each symbol hovers at the same place, in front of the helmet.
const SYMBOLS = {
  leaf: (size, x, y) => place(LEAF, size / 279, x - 320 * size / 279, y - 234.5 * size / 279),
  question: (size, x, y) => place(QUESTION, size / 100, x, y),
  pause: (size, x, y) => place(box(-38, -45, 27, 90, 8) + box(11, -45, 27, 90, 8), size / 100, x, y),
  lock: (size, x, y) => place(
    box(-38, -8, 76, 56, 10) + 'M-29 -8V-21C-29 -37 -16 -50 0 -50C16 -50 29 -37 29 -21V-8H16V-21C16 -30 9 -37 0 -37C-9 -37 -16 -30 -16 -21V-8z',
    size / 100, x, y),
};

const EYES = {
  surprised: [oval(35, 59.5, 6, 8.5), oval(61, 59.5, 6, 8.5)],
  calm: [oval(35, 60, 4.5, 5.5), oval(61, 60, 4.5, 5.5)],
};
const PUPILS = [oval(35, 60.5, 2.6, 4), oval(61, 60.5, 2.6, 4)];
const SURPRISED_MOUTH = oval(48, 84, 4.5, 6);
const SMILE = 'M39 80C42 87.5 54 87.5 57 80C52 83 44 83 39 80z';

// ---------- The family. A face means the app is watching. An empty helmet means nobody is. ----------
const RED = { shell: '#D52B1E', dark: '#7E120A', face: '#FFD9D2', lens: '#5A0B05' };
const BLUE = { shell: '#1F78B4', dark: '#0B4269', face: '#D5EAF8', lens: '#08304D' };
const GRAY = { shell: '#8B9197', dark: '#4E545A', face: '#62686E', lens: '#B9BEC3' };
const AMBER = { shell: '#E08A00', dark: '#7A4700', face: '#8F5606', lens: '#F4CF94' };
const FAMILY = [
  { name: 'new_work', title: 'Calendar changed', colors: RED, face: 'surprised', symbol: 'leaf' },
  { name: 'no_changes', title: 'No new changes', colors: BLUE, face: 'calm' },
  { name: 'no_connection', title: 'Last 2 connections failed', colors: GRAY, symbol: 'question' },
  { name: 'paused', title: 'Paused until tomorrow', colors: GRAY, symbol: 'pause' },
  { name: 'login_failed', title: 'Login failed', colors: AMBER, symbol: 'lock' },
];

/** Full color: a list of filled shapes, back to front. */
function color({ colors: c, face, symbol }) {
  const shapes = [[face ? HELMET : EMPTY_HELMET, c.shell], [VENTS, c.dark], [face ? FACE : INSIDE, c.face], [STRAP, c.dark], [lens(4), c.dark], [lens(0), c.lens]];
  if (face) {
    for (const eye of EYES[face]) shapes.push([eye, '#FFFFFF']);
    if (face === 'surprised') for (const pupil of PUPILS) shapes.push([pupil, c.lens]);
    shapes.push([face === 'surprised' ? SURPRISED_MOUTH : SMILE, c.lens]);
  } else {
    shapes.push([GLARE, '#FFFFFF', 0.45]);
  }
  if (symbol) {
    shapes.push([SYMBOLS[symbol](29, 48, 26.5), '#000000', 0.35]);
    shapes.push([SYMBOLS[symbol](29, 48, 23), '#FFFFFF']);
  }
  return shapes;
}

/** One color, for the status bar: holes are cut out of a solid helmet. */
function mono({ face, symbol }) {
  const head = face
    ? 'M48 2C22 2 7 21 7 48V69C7 78 13 84 22 84H25C29 90 37 95 48 95C59 95 67 90 71 84H74C83 84 89 78 89 69V48C89 21 74 2 48 2z'
    : 'M48 2C22 2 7 21 7 48V76C7 86 13 92 21 92C28 92 30 88 31 85C33 79 39 76 48 76C57 76 63 79 65 85C66 88 68 92 75 92C83 92 89 86 89 76V48C89 21 74 2 48 2z';
  const holes = [box(15, 44, 66, 25, 11)];
  if (face === 'surprised') holes.push(oval(34, 56.5, 6, 8.5), oval(62, 56.5, 6, 8.5), oval(48, 82, 5, 6.5));
  if (face === 'calm') holes.push(oval(34, 56.5, 5.5, 5.5), oval(62, 56.5, 5.5, 5.5), 'M37 77C41 88 55 88 59 77C53 81 43 81 37 77z');
  if (symbol) holes.push(SYMBOLS[symbol](31, 48, 24));
  return [[head + holes.join(''), '#FFFFFF', 1, true]];
}

// ---------- Output ----------
const svg = (shapes, size = 96, fill) =>
  `<svg width="${size}" height="${size}" viewBox="0 0 96 96" xmlns="http://www.w3.org/2000/svg">` +
  shapes.map(([d, f, a = 1, holes]) =>
    `<path d="${d}" fill="${fill || f}"${a < 1 ? ` fill-opacity="${a}"` : ''}${holes ? ' fill-rule="evenodd"' : ''}/>`).join('') + '</svg>';

function android(shapes, { size, viewport = 96, offset = 0 }) {
  const paths = shapes.map(([d, f, a = 1, holes]) => `    <path
        android:fillColor="${f}"${a < 1 ? `\n        android:fillAlpha="${a}"` : ''}${holes ? '\n        android:fillType="evenOdd"' : ''}
        android:pathData="${d}"
        tools:ignore="VectorPath" />`).join('\n');
  const body = offset ? `    <group android:translateX="${offset}" android:translateY="${offset}">\n${paths}\n    </group>` : paths;
  return `<!-- Made by docs/graphics/generate.js. Change it there. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools"
    android:width="${size}dp"
    android:height="${size}dp"
    android:viewportWidth="${viewport}"
    android:viewportHeight="${viewport}">
${body}
</vector>
`;
}

module.exports = { FAMILY, color, mono, svg };

if (require.main === module) (async () => {
  const fs = require('fs'), { chromium } = require('playwright');
  process.chdir(__dirname);
  for (const one of FAMILY) {
    fs.writeFileSync(`${RES}status_${one.name}.xml`, android(color(one), { size: 96 }));
    fs.writeFileSync(`${RES}ic_status_${one.name}.xml`, android(mono(one), { size: 24 }));
  }
  const calm = FAMILY.find(one => one.name === 'no_changes');
  // Launchers crop to a circle of 66 out of 108, so the helmet is drawn small in the middle.
  fs.writeFileSync(`${RES}ic_launcher_foreground.xml`, android(color(calm), { size: 108, viewport: 180, offset: 42 }));
  fs.writeFileSync(`${RES}ic_launcher_monochrome.xml`, android(mono(calm), { size: 108, viewport: 180, offset: 42 }));

  const cell = one => `<div class="c">${svg(color(one), 190)}<b>${one.title}</b>
    <div class="r">${svg(color(one), 48)}${svg(color(one), 32)}
    <i style="background:${one.colors.shell}">${svg(mono(one), 24)}</i>${svg(mono(one), 24, '#1a1c1e')}</div></div>`;
  const page = `<!doctype html><meta charset="utf-8"><style>@import url(node_modules/@fontsource/roboto/500.css);
    body{margin:0;width:max-content;font:500 17px Roboto;color:#1a1c1e;background:#fff}.s{display:flex;gap:26px;padding:30px}
    .c{width:220px;text-align:center}.c b{display:block;margin:12px 0;font-weight:500}.r{display:flex;gap:14px;align-items:center;justify-content:center}
    i{width:40px;height:40px;border-radius:50%;display:grid;place-items:center}.d{background:#1b1d20;color:#e5e7ea}.d .r>svg:last-child path{fill:#e5e7ea}</style>
    <div class="s">${FAMILY.map(cell).join('')}</div><div class="s d">${FAMILY.map(cell).join('')}</div>`;
  fs.writeFileSync('sheet.html', page);
  const browser = await chromium.launch(), tab = await browser.newPage({ deviceScaleFactor: 2, viewport: { width: 1400, height: 900 } });
  await tab.goto(`file://${__dirname}/sheet.html`);
  await tab.evaluate(() => document.fonts.ready);
  await tab.locator('body').screenshot({ path: 'status-graphics.png' });
  fs.unlinkSync('sheet.html');
  await browser.close();
})();
