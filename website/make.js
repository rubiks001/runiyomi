// Puts an element together. What someone wrote only ever becomes text, never a part of the page.
export function make(tag, { text, ...more } = {}, ...inner) {
  const one = Object.assign(document.createElement(tag), more);
  if (text !== undefined) one.textContent = text;
  one.append(...inner);
  return one;
}
