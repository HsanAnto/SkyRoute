/** A contract file read as text, imported with `with { loader: 'text' }`. */
declare module '*.yaml' {
  const text: string;
  export default text;
}
