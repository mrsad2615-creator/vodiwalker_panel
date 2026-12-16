import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import path from 'node:path';

const root = process.cwd();
function sourceFiles(directory: string): string[] {
  return readdirSync(directory).flatMap((name) => {
    const file = path.join(directory, name);
    return statSync(file).isDirectory() ? sourceFiles(file) : /\.(ts|tsx)$/.test(file) ? [file] : [];
  });
}

describe('offline and no-AI policy guard', () => {
  it('removes network permissions at Android manifest merge', () => {
    const manifest = readFileSync(path.join(root, 'android/app/src/main/AndroidManifest.xml'), 'utf8');
    expect(manifest).toContain('android.permission.INTERNET" tools:node="remove"');
    expect(manifest).toContain('android.permission.ACCESS_NETWORK_STATE" tools:node="remove"');
  });

  it('contains no network client calls in application TypeScript services', () => {
    const files = sourceFiles(path.join(root, 'src/lib'));
    const networkApi = /\bfetch\s*\(|\bXMLHttpRequest\b|\bWebSocket\s*\(/;
    const hits = files.filter((file) => networkApi.test(readFileSync(file, 'utf8')));
    expect(hits).toEqual([]);
  });

  it('has no AI SDK dependency or AI settings in the live domain model', () => {
    const pkg = JSON.parse(readFileSync(path.join(root, 'package.json'), 'utf8')) as { dependencies?: Record<string, string>; devDependencies?: Record<string, string> };
    const deps = { ...pkg.dependencies, ...pkg.devDependencies };
    expect(Object.keys(deps).filter((name) => /openai|anthropic|generative.?ai|transformers|llama/i.test(name))).toEqual([]);
    const domain = readFileSync(path.join(root, 'src/types/domain.ts'), 'utf8');
    expect(domain).not.toMatch(/\bai(?:Enabled|BaseUrl|Model|Key|AutoApply|ConsentAt)\b/);
  });
});
