// Turns what was typed in the address bar into a URL or a search.
function toURL(input) {
  const text = input.trim();
  if (!text) return null;
  if (/^(https?|file):\/\//i.test(text)) return text;
  if (/^(localhost|127\.0\.0\.1)(:\d+)?(\/.*)?$/i.test(text)) return 'http://' + text;
  if (/^[^\s/]+\.[a-z]{2,}(:\d+)?([/?#]\S*)?$/i.test(text)) return 'https://' + text;
  return 'https://duckduckgo.com/?q=' + encodeURIComponent(text);
}
module.exports = { toURL };
