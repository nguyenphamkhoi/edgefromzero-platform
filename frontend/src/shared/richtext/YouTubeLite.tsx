import { useState } from 'react';

interface YouTubeLiteProps {
  id: string;
  title?: string;
}

/**
 * A YouTube video that loads only on click (the old blog's rule): a thumbnail from `i.ytimg.com` and a play button first,
 * the `youtube-nocookie.com` iframe after the click.
 */
export function YouTubeLite({ id, title = 'YouTube video' }: YouTubeLiteProps) {
  const [playing, setPlaying] = useState(false);
  const frame = { position: 'relative', width: '100%', aspectRatio: '16 / 9', margin: '16px 0' } as const;

  if (playing) {
    return (
      <div style={frame}>
        <iframe
          src={`https://www.youtube-nocookie.com/embed/${encodeURIComponent(id)}?autoplay=1`}
          title={title}
          allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
          allowFullScreen
          referrerPolicy="strict-origin-when-cross-origin"
          style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', border: 0 }}
        />
      </div>
    );
  }
  return (
    <div style={frame}>
      <button
        type="button"
        onClick={() => setPlaying(true)}
        aria-label={`Play video: ${title}`}
        style={{ position: 'absolute', inset: 0, padding: 0, border: 0, cursor: 'pointer', background: '#000' }}
      >
        <img
          src={`https://i.ytimg.com/vi/${encodeURIComponent(id)}/hqdefault.jpg`}
          alt=""
          loading="lazy"
          style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
        />
        <span
          aria-hidden="true"
          style={{
            position: 'absolute',
            top: '50%',
            left: '50%',
            transform: 'translate(-50%, -50%)',
            width: 68,
            height: 48,
            borderRadius: 12,
            background: 'rgba(204, 0, 0, 0.9)',
            color: '#fff',
            fontSize: 24,
            lineHeight: '48px',
          }}
        >
          ▶
        </span>
      </button>
    </div>
  );
}
