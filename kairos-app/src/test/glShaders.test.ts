import { describe, expect, it } from 'vitest';
import * as glKit from '@/components/gl/glKit';
import * as orbitKit from '@/components/gl/orbitKit';

/**
 * jsdom has no WebGL, so a shader that fails to link never fails a test: the
 * renderer's init throws, the stage quietly falls back to SVG, and the phone
 * shows a flat chart instead of the orbit (R32: the glass towers' `uScale` was
 * highp in the vertex stage and mediump in the fragment stage). GLSL ES 1.00
 * requires a uniform used by both stages to have the same precision; this scan
 * checks that for every *_VS / *_FS pair the app ships.
 */

type Decl = { type: string; precision: string };

const FLOATY = /^(float|vec[234]|mat[234])$/;

function uniforms(source: string, stage: 'vertex' | 'fragment'): Map<string, Decl> {
  const defaultFloat = /precision\s+(highp|mediump|lowp)\s+float\s*;/.exec(source)?.[1] ?? (stage === 'vertex' ? 'highp' : 'none');
  const out = new Map<string, Decl>();
  for (const match of source.matchAll(/uniform\s+(?:(highp|mediump|lowp)\s+)?(\w+)\s+([^;]+);/g)) {
    const [, explicit, type, names] = match;
    for (const raw of names.split(',')) {
      const name = raw.trim().replace(/\[.*$/, '');
      out.set(name, { type, precision: explicit ?? (FLOATY.test(type) ? defaultFloat : 'n/a') });
    }
  }
  return out;
}

const kits: Record<string, unknown> = { ...glKit, ...orbitKit };
const pairs = Object.keys(kits)
  .filter((key) => key.endsWith('_VS') && typeof kits[key.replace(/_VS$/, '_FS')] === 'string')
  .map((key) => [key.replace(/_VS$/, ''), kits[key] as string, kits[key.replace(/_VS$/, '_FS')] as string] as const);

describe('GL shader pairs', () => {
  it('finds the shipped programs', () => {
    expect(pairs.map(([name]) => name)).toEqual(expect.arrayContaining(['LIT', 'FLOOR', 'SKY', 'ORB', 'TOWER', 'MOTE']));
  });

  it.each(pairs)('%s: every uniform both stages use has one type and one precision', (_name, vs, fs) => {
    const vertex = uniforms(vs, 'vertex');
    const fragment = uniforms(fs, 'fragment');
    const mismatches: string[] = [];
    for (const [name, v] of vertex) {
      const f = fragment.get(name);
      if (!f) continue;
      if (v.type !== f.type || v.precision !== f.precision) mismatches.push(`${name}: ${v.precision} ${v.type} (VS) vs ${f.precision} ${f.type} (FS)`);
    }
    expect(mismatches).toEqual([]);
  });
});
