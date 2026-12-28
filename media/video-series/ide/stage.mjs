// Off camera, once the IDE is up: what it says the first time is closed, and the project's files take less room.
import { click, drag, key, wait, shot } from './hand.mjs';
await click({ x: 1568, y: 993 }, { seconds: 0.2 }); await wait(0.4);
await drag({ x: 684, y: 700 }, { x: 400, y: 700 }, { seconds: 0.3 }); await wait(0.5);
await click({ x: 133, y: 126 }, { button: 3 }); await wait(4); await key('Escape'); await wait(0.5);   // the first menu is slow
await click({ x: 133, y: 126 }); await wait(0.5); await shot('stage');
process.exit();
