/**
 * Pull new messages from the Discord feedback channel into one local inbox file.
 *
 *   npm run feedback                → append new messages to .claude/requirements/FEEDBACK-INBOX.md
 *   npm run feedback -- --dry-run   → print what would be appended, touch nothing
 *   npm run feedback -- --self-test → run the formatting check (no network)
 *
 * Env: DISCORD_BOT_TOKEN (bot needs View Channel + Read Message History + Message Content
 * intent) and DISCORD_FEEDBACK_CHANNEL (channel id). The cursor (last message id read) lives
 * next to the inbox, so each run only fetches what's new. Read-only on Discord.
 */
import assert from 'assert';
import * as fs from 'fs';
import * as path from 'path';
import { fileURLToPath } from 'url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const INBOX = path.join(ROOT, '.claude', 'requirements', 'FEEDBACK-INBOX.md');
const CURSOR = path.join(ROOT, '.claude', 'requirements', '.feedback-cursor');
const API = 'https://discord.com/api/v10';

interface Msg {
  id: string;
  content: string;
  timestamp: string;
  author: { username: string; global_name?: string | null; bot?: boolean };
  attachments: { url: string; filename: string }[];
}

export function formatEntry(m: Msg, link: string): string {
  const who = m.author.global_name || m.author.username;
  const body = m.content.trim() ? m.content.trim().replace(/^/gm, '> ') : '> _(no text)_';
  const files = m.attachments.map(a => `\n- attachment: [${a.filename}](${a.url})`).join('');
  return `### ${m.timestamp.slice(0, 16).replace('T', ' ')} — ${who}\n${body}${files}\n\n[jump](${link}) · status: **new**\n`;
}

async function get<T>(url: string, token: string): Promise<T> {
  for (;;) {
    const res = await fetch(url, { headers: { Authorization: `Bot ${token}` } });
    if (res.status === 429) {
      const { retry_after } = (await res.json()) as { retry_after: number };
      await new Promise(r => setTimeout(r, Math.ceil(retry_after * 1000)));
      continue;
    }
    if (!res.ok) throw new Error(`${res.status} ${res.statusText} on ${url}: ${await res.text()}`);
    return (await res.json()) as T;
  }
}

async function main() {
  const token = process.env.DISCORD_BOT_TOKEN;
  const channel = process.env.DISCORD_FEEDBACK_CHANNEL;
  if (!token || !channel) throw new Error('Set DISCORD_BOT_TOKEN and DISCORD_FEEDBACK_CHANNEL.');
  const dry = process.argv.includes('--dry-run');

  const { guild_id } = await get<{ guild_id?: string }>(`${API}/channels/${channel}`, token);
  let after = fs.existsSync(CURSOR) ? fs.readFileSync(CURSOR, 'utf8').trim() : '0';
  const all: Msg[] = [];
  for (;;) {
    const page = await get<Msg[]>(`${API}/channels/${channel}/messages?limit=100&after=${after}`, token);
    if (!page.length) break;
    all.push(...page);
    after = page.map(m => BigInt(m.id)).reduce((a, b) => (a > b ? a : b)).toString();
    if (page.length < 100) break;
  }
  all.sort((a, b) => (BigInt(a.id) < BigInt(b.id) ? -1 : 1));
  const human = all.filter(m => !m.author.bot);
  const text = human
    .map(m => formatEntry(m, `https://discord.com/channels/${guild_id ?? '@me'}/${channel}/${m.id}`))
    .join('\n');

  if (dry) { console.log(text || 'No new messages.'); return; }
  if (text) {
    if (!fs.existsSync(INBOX)) fs.writeFileSync(INBOX, '# Feedback Inbox (Discord)\n\nStatus: new → triaged → done / wontfix.\n\n');
    fs.appendFileSync(INBOX, `\n## Pulled ${new Date().toISOString().slice(0, 16).replace('T', ' ')} (${human.length})\n\n${text}`);
  }
  if (all.length) fs.writeFileSync(CURSOR, after); // only after the inbox write succeeded
  console.log(`${human.length} new message(s)${human.length ? ` → ${path.relative(ROOT, INBOX)}` : ''}.`);
}

function selfTest() {
  const e = formatEntry(
    { id: '1', content: 'AP bar wrong\nafter rest', timestamp: '2026-11-26T18:05:00.000Z',
      author: { username: 'bob', global_name: 'Bob' }, attachments: [{ url: 'u', filename: 'shot.png' }] },
    'L');
  assert.ok(e.startsWith('### 2026-11-26 18:05 — Bob\n> AP bar wrong\n> after rest'), e);
  assert.ok(e.includes('[shot.png](u)') && e.includes('[jump](L)'), e);
  console.log('self-test ok');
}

if (process.argv.includes('--self-test')) selfTest();
else main().catch(e => { console.error(e.message); process.exit(1); });
