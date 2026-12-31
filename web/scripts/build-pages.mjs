// Turns docs/PRIVACY.md and docs/SUPPORT.md into dist/privacy.html and dist/support.html, so the page people read and
// the text we keep are one and the same. Run last, after build-sw: these pages aren't part of the app's saved files.
// Only the Markdown those two files use is understood. Anything else stops the build rather than showing up as symbols.
import { copyFileSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const at = (p) => fileURLToPath(new URL(p, import.meta.url));
const escape = (s) => s.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;");
const PAGES = { "PRIVACY.md": "/privacy", "SUPPORT.md": "/support" };

const address = (to) => {
  const page = PAGES[to];
  if (page) return page;
  if (!/^(https:\/\/|mailto:)/.test(to)) throw new Error(`A link to ${to} would lead nowhere on the website`);
  return to;
};
export const inline = (text) =>
  escape(text)
    .replace(/`([^`]+)`/g, "<code>$1</code>")
    .replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, (_, label, to) => `<a href="${address(to)}">${label}</a>`)
    .replace(/\*\*(.+?)\*\*/g, "<b>$1</b>")
    .replace(/(^|[\s(])\*([^*\s][^*]*)\*/g, "$1<em>$2</em>")
    .replace(/^_(.+)_$/, "<em>$1</em>");
const slug = (s) => s.toLowerCase().replace(/^\d+\.\s*/, "").replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "");
const cells = (row) => row.replace(/^\||\|$/g, "").split("|").map((c) => c.trim());

export function toHtml(md) {
  const out = [], heads = [];
  for (const block of md.trim().split(/\n{2,}/)) {
    const rows = block.split("\n"), first = rows[0];
    const head = /^(#{1,3}) (.+)$/.exec(first);
    if (head && rows.length === 1) {
      const n = head[1].length, id = slug(head[2]);
      if (n === 2) heads.push([id, head[2]]);
      out.push(`<h${n} id="${id}">${inline(head[2])}</h${n}>`);
    } else if (first.startsWith("|")) {
      const names = cells(first);
      const body = rows.slice(2).map((r) => `<tr>${cells(r).map((c, i) => (i ? `<td data-label="${escape(names[i])}">${inline(c)}</td>` : `<th scope="row">${inline(c)}</th>`)).join("")}</tr>`);
      out.push(`<table><thead><tr>${names.map((c) => `<th scope="col">${inline(c)}</th>`).join("")}</tr></thead><tbody>${body.join("")}</tbody></table>`);
    } else if (/^(- |\d+\. )/.test(first)) {
      const tag = first.startsWith("- ") ? "ul" : "ol";
      if (!rows.every((r) => /^(- |\d+\. )/.test(r))) throw new Error(`Not a plain list: ${first}`);
      out.push(`<${tag}>${rows.map((r) => `<li>${inline(r.replace(/^(- |\d+\. )/, ""))}</li>`).join("")}</${tag}>`);
    } else if (/^\*\*[^*]+\*\*$/.test(first) && rows.length > 1) {
      out.push(`<h3>${inline(first.slice(2, -2))}</h3><p>${inline(rows.slice(1).join(" "))}</p>`);
    } else if (/^[#>]|^```|^!\[/.test(first)) {
      throw new Error(`build-pages.mjs doesn't know: ${first}`);
    } else out.push(`<p>${inline(rows.join(" "))}</p>`);
  }
  return { html: out.join("\n"), heads };
}

export function page(md, path) {
  const { html, heads } = toHtml(md), title = /^# (.+)$/m.exec(md)[1], other = path === "/privacy" ? ["/support", "Support"] : ["/privacy", "Privacy policy"];
  // The title and its date stand above the contents on a phone, and beside them on a computer.
  const at = html.indexOf("\n<", html.indexOf("\n<") + 1);
  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover" />
    <title>${escape(title)}</title>
    <meta name="color-scheme" content="dark" />
    <meta name="theme-color" content="#050506" />
    <link rel="icon" href="/icons/favicon-32.png" type="image/png" sizes="32x32" />
    <link rel="icon" href="/icons/favicon.svg" type="image/svg+xml" />
    <link rel="canonical" href="https://keepsky.mahakf.xyz${path}" />
    <link rel="stylesheet" href="/pages.css" />
  </head>
  <body>
    <a class="skip" href="#text">Skip to the text</a>
    <header><a class="name" href="/"><img src="/icons/favicon.svg" alt="" width="28" height="28" />Keepsky</a><a href="${other[0]}">${other[1]}</a></header>
    <main id="text">
      <div class="title">
${html.slice(0, at)}
      </div>
      <nav aria-label="On this page"><p>On this page</p><ul>${heads.map(([id, t]) => `<li><a href="#${id}">${inline(t)}</a></li>`).join("")}</ul></nav>
      <article>
${html.slice(at + 1)}
      </article>
    </main>
  </body>
</html>
`;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  for (const [file, path] of Object.entries(PAGES)) writeFileSync(at(`../dist${path}.html`), page(readFileSync(at(`../../docs/${file}`), "utf8"), path));
  copyFileSync(at("./pages.css"), at("../dist/pages.css"));
  console.log("privacy.html, support.html");
}
