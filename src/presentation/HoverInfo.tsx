import { useRef, type ReactNode } from 'react';

const EDGE = 8;

/**
 * Inline wrapper that reveals a small tooltip on hover (and keyboard focus when
 * the wrapper isn't already inside a focusable control). CSS shows/hides it —
 * see `.hoverinfo` in index.css; on show it is nudged back inside the viewport so
 * a chip near the edge doesn't cut its tooltip off (feedback F08). Renders nothing
 * extra when `info` is empty.
 */
export function HoverInfo({
  info,
  children,
  focusable = true,
}: {
  info: ReactNode;
  children: ReactNode;
  focusable?: boolean;
}) {
  const pop = useRef<HTMLSpanElement>(null);
  if (!info) return <>{children}</>;

  function clamp() {
    const el = pop.current;
    if (!el) return;
    el.style.marginLeft = '0px';
    const r = el.getBoundingClientRect();
    if (r.width === 0) return; // not shown
    const shift =
      r.left < EDGE ? EDGE - r.left : r.right > window.innerWidth - EDGE ? window.innerWidth - EDGE - r.right : 0;
    el.style.marginLeft = `${shift}px`;
  }

  return (
    <span className="hoverinfo" tabIndex={focusable ? 0 : undefined} onMouseEnter={clamp} onFocus={clamp}>
      {children}
      <span className="hoverinfo-pop" role="tooltip" ref={pop}>
        {info}
      </span>
    </span>
  );
}
