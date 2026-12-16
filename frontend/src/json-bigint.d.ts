declare module 'json-bigint' {
  export default function json(options: { storeAsString: boolean }): {
    parse(input: string): unknown;
  };
}
