// Turns what was typed in the address bar into a URL or a search.
const ENGINES = {
  Google: 'https://www.google.com/search?q=%s',
  DuckDuckGo: 'https://duckduckgo.com/?q=%s',
  Bing: 'https://www.bing.com/search?q=%s',
  Brave: 'https://search.brave.com/search?q=%s',
  Perplexity: 'https://www.perplexity.ai/search?q=%s'
};

function toURL(input, template = ENGINES.Google) {
  const text = input.trim();
  if (!text) return null;
  if (/^(https?|file):\/\//i.test(text)) return text;
  if (/^(localhost|127\.0\.0\.1)(:\d+)?(\/.*)?$/i.test(text)) return 'http://' + text;
  if (/^[^\s/]+\.[a-z]{2,}(:\d+)?([/?#]\S*)?$/i.test(text)) return 'https://' + text;
  return template.replace('%s', () => encodeURIComponent(text));
}
module.exports = { toURL, ENGINES };
