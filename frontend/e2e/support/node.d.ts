// The few parts of Node.js the browser tests use. The full types are a package of their own, which nothing else here
// needs.

declare const process: {
  readonly platform: string;
  readonly execPath: string;
  readonly env: Record<string, string | undefined>;
};
declare const __dirname: string;

declare module 'node:child_process' {
  interface Result {
    readonly status: number | null;
    readonly stdout: string;
    readonly stderr: string;
    readonly error?: Error;
  }
  export function spawnSync(
    command: string,
    args: readonly string[],
    options: {
      readonly cwd?: string;
      readonly env?: Record<string, string | undefined>;
      readonly encoding: 'utf8';
      readonly timeout: number;
    },
  ): Result;
}

declare module 'node:fs' {
  export function existsSync(path: string): boolean;
  export function readFileSync(path: string, encoding: 'utf8'): string;
  export function mkdirSync(path: string, options: { readonly recursive: true }): void;
  export function writeFileSync(
    path: string,
    text: string,
    options?: { readonly mode: number },
  ): void;
}

declare module 'node:path' {
  export const delimiter: string;
  export function dirname(path: string): string;
  export function join(...parts: string[]): string;
}
