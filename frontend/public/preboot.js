// Before Angular boots: the theme and language the reader chose, so the first
// paint is already in them rather than flashing Classic and English. A file,
// not an inline script, so the Content-Security-Policy stays script-src
// 'self'. The keys and values mirror src/app/core/theme.ts and i18n.ts.
(function () {
  var themes = ['classic', 'magic', 'ocean'];
  var theme = localStorage.getItem('bms.theme');
  document.documentElement.dataset.theme = themes.indexOf(theme) >= 0 ? theme : 'classic';
  // As initialLanguage: the stored choice, else the browser's, else English.
  var languages = ['en', 'fr', 'de', 'es'];
  var stored = localStorage.getItem('bms.language');
  var browser = navigator.language.slice(0, 2).toLowerCase();
  document.documentElement.lang =
    languages.indexOf(stored) >= 0 ? stored : languages.indexOf(browser) >= 0 ? browser : 'en';
})();
