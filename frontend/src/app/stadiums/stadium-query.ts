/** Longest search the API accepts. */
export const LONGEST_QUERY = 100;

const SHORTEST_QUERY = 2;

/**
 * Search really sent for a typed text: trimmed, cut to the length the API accepts without splitting a character in
 * two, empty when too short.
 */
export function toQuery(typed: string): string {
  const query = typed
    .trim()
    .slice(0, LONGEST_QUERY)
    .replace(/[\uD800-\uDBFF]$/, '');
  return query.length < SHORTEST_QUERY ? '' : query;
}
