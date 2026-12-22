// Checks invented answers of the tests against contracts/openapi/public-search.yaml, so wrong test data cannot hide a
// real mismatch (tech-stack-decisions.md, "Matching the contract"). It reads only the YAML and the schema words that
// file uses, and stops with an error on anything else, so a new word in the contract is never skipped in silence.

type Yaml = string | number | boolean | null | Yaml[] | { [key: string]: Yaml };
type YamlMap = Record<string, Yaml>;

/** Gives a function that lists what is wrong with a value, for a schema of the contract such as `SearchResult`. */
export function contractCheck(text: string): (schema: string, value: unknown) => string[] {
  const root = readYaml(text) as YamlMap;
  const schemas = (root['components'] as YamlMap)['schemas'] as YamlMap;
  return (name, value) => {
    if (!(name in schemas)) {
      throw new Error(`The contract has no schema ${name}`);
    }
    return problems(schemas[name], value, name, schemas);
  };
}

const NOT_CHECKED = new Set(['description', 'default']);

function problems(schema: Yaml, value: unknown, at: string, schemas: YamlMap): string[] {
  if (typeof schema === 'boolean') {
    return schema ? [] : [`${at} must be absent`];
  }
  const found: string[] = [];
  const rules = schema as YamlMap;
  const fail = (text: string) => found.push(`${at} ${text}`);
  const isObject = typeof value === 'object' && value !== null && !Array.isArray(value);

  for (const [word, rule] of Object.entries(rules)) {
    switch (word) {
      case '$ref':
        found.push(...problems(schemas[String(rule).split('/').at(-1) ?? ''], value, at, schemas));
        break;
      case 'type':
        if (!hasType(value, String(rule))) {
          fail(`must be ${rule}`);
        }
        break;
      case 'required':
        for (const name of rule as string[]) {
          if (isObject && !(name in value)) {
            fail(`needs ${name}`);
          }
        }
        break;
      case 'properties':
        for (const [name, inner] of Object.entries(rule as YamlMap)) {
          const part = isObject ? (value as Record<string, unknown>)[name] : undefined;
          if (part !== undefined) {
            found.push(...problems(inner, part, `${at}.${name}`, schemas));
          }
        }
        break;
      case 'items':
        if (Array.isArray(value)) {
          value.forEach((item, i) => found.push(...problems(rule, item, `${at}[${i}]`, schemas)));
        }
        break;
      case 'enum':
        if (!(rule as unknown[]).includes(value)) {
          fail(`must be one of ${rule}`);
        }
        break;
      case 'const':
        if (value !== rule) {
          fail(`must be ${rule}`);
        }
        break;
      case 'pattern':
        if (typeof value === 'string' && !new RegExp(String(rule)).test(value)) {
          fail(`must match ${rule}`);
        }
        break;
      case 'format':
        if (!hasFormat(String(value), String(rule))) {
          fail(`must be a ${rule}`);
        }
        break;
      case 'maxLength':
        if (typeof value === 'string' && value.length > Number(rule)) {
          fail(`must have at most ${rule} characters`);
        }
        break;
      case 'minimum':
      case 'maximum':
        if (word === 'minimum' ? Number(value) < Number(rule) : Number(value) > Number(rule)) {
          fail(`has the ${word} ${rule}`);
        }
        break;
      case 'minItems':
      case 'maxItems':
        if (Array.isArray(value)) {
          const size = value.length;
          if (word === 'minItems' ? size < Number(rule) : size > Number(rule)) {
            fail(`has the ${word} ${rule}`);
          }
        }
        break;
      case 'if': {
        const branch = problems(rule, value, at, schemas).length === 0 ? 'then' : 'else';
        if (branch in rules) {
          found.push(...problems(rules[branch], value, at, schemas));
        }
        break;
      }
      case 'then':
      case 'else':
        break;
      default:
        if (!NOT_CHECKED.has(word)) {
          throw new Error(`The contract check does not know the word "${word}" at ${at}`);
        }
    }
  }
  return found;
}

function hasType(value: unknown, type: string): boolean {
  switch (type) {
    case 'object':
      return typeof value === 'object' && value !== null && !Array.isArray(value);
    case 'array':
      return Array.isArray(value);
    case 'integer':
      return Number.isInteger(value);
    case 'string':
    case 'boolean':
      return typeof value === type;
    default:
      throw new Error(`The contract check does not know the type "${type}"`);
  }
}

function hasFormat(value: string, format: string): boolean {
  switch (format) {
    case 'date':
      return /^\d{4}-\d{2}-\d{2}$/.test(value);
    case 'uri':
      return URL.canParse(value);
    default:
      throw new Error(`The contract check does not know the format "${format}"`);
  }
}

interface Line {
  readonly indent: number;
  readonly text: string;
}

/** Reads the part of YAML the contracts use: block maps and lists, `>-` texts, and `{ }` and `[ ]` on one line. */
export function readYaml(text: string): Yaml {
  const lines: Line[] = text
    .split(/\r?\n/)
    .filter((line) => line.trim() !== '' && !line.trim().startsWith('#'))
    .map((line) => ({ indent: line.length - line.trimStart().length, text: line.trim() }));
  let at = 0;

  function block(indent: number): Yaml {
    return lines[at].text.startsWith('- ') ? list(indent) : map(indent);
  }

  function list(indent: number): Yaml[] {
    const items: Yaml[] = [];
    while (at < lines.length && lines[at].indent === indent && lines[at].text.startsWith('- ')) {
      const rest = lines[at].text.slice(2).trim();
      if (/^[[{]/.test(rest) || !KEY.test(rest)) {
        items.push(inline(rest));
        at++;
      } else {
        lines[at] = { indent: indent + 2, text: rest };
        items.push(map(indent + 2));
      }
    }
    return items;
  }

  function map(indent: number): YamlMap {
    const result: YamlMap = {};
    while (at < lines.length && lines[at].indent === indent && !lines[at].text.startsWith('- ')) {
      const parts = KEY.exec(lines[at].text);
      if (!parts) {
        throw new Error(`Not a YAML entry this reader knows: ${lines[at].text}`);
      }
      const key = parts[1].replace(/^'|'$/g, '');
      const rest = parts[2];
      at++;
      if (rest === '>-') {
        const words: string[] = [];
        while (at < lines.length && lines[at].indent > indent) {
          words.push(lines[at++].text);
        }
        result[key] = words.join(' ');
      } else if (rest) {
        result[key] = inline(rest);
      } else {
        result[key] = block(lines[at].indent);
      }
    }
    return result;
  }

  const value = block(0);
  if (at < lines.length) {
    throw new Error(`Not a YAML line this reader knows: ${lines[at].text}`);
  }
  return value;
}

const KEY = /^('[^']*'|[^\s:'{[][^:]*):(?:\s+(.*))?$/;

function inline(text: string): Yaml {
  let at = 0;

  function skipSpace(): void {
    while (text[at] === ' ') {
      at++;
    }
  }

  function value(ends: string): Yaml {
    skipSpace();
    if (text[at] === '{') {
      return collection('}', {});
    }
    if (text[at] === '[') {
      return collection(']', []);
    }
    if (text[at] === "'") {
      const end = text.indexOf("'", at + 1);
      const quoted = text.slice(at + 1, end);
      at = end + 1;
      return quoted;
    }
    const start = at;
    while (at < text.length && !ends.includes(text[at])) {
      at++;
    }
    return scalar(text.slice(start, at).trim());
  }

  function collection<T extends YamlMap | Yaml[]>(close: string, result: T): T {
    at++;
    skipSpace();
    while (text[at] !== close) {
      if (at >= text.length) {
        throw new Error(`Not closed: ${text}`);
      }
      if (Array.isArray(result)) {
        result.push(value(`,${close}`));
      } else {
        const end = text.indexOf(':', at);
        const key = text.slice(at, end).trim();
        at = end + 1;
        (result as YamlMap)[key] = value(`,${close}`);
      }
      skipSpace();
      if (text[at] === ',') {
        at++;
        skipSpace();
      }
    }
    at++;
    return result;
  }

  return value('');
}

function scalar(text: string): Yaml {
  if (text === 'true' || text === 'false') {
    return text === 'true';
  }
  return /^-?\d+$/.test(text) ? Number(text) : text;
}
