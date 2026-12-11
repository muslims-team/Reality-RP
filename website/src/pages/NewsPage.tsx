import { ArrowLeft, Calendar, Newspaper, Pin } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '../components/ui/Badge';
import { api } from '../lib/api';
import { formatDateTime } from '../lib/format';
import type { AnnouncementPost } from '../types/api';

const CATEGORIES = ['all', 'announcement', 'update', 'event', 'maintenance'] as const;

export function NewsPage() {
  const { slug } = useParams<{ slug?: string }>();
  const [category, setCategory] = useState<string>('all');
  const [posts, setPosts] = useState<AnnouncementPost[]>([]);
  const [selectedPost, setSelectedPost] = useState<AnnouncementPost | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setLoading(true);
    setError(null);
    if (slug) {
      api
        .getNewsPost(slug)
        .then((res) => {
          setSelectedPost(res.post);
          document.title = `${res.post.title} | Vespera SMP`;
        })
        .catch((err) => {
          setError(err instanceof Error ? err.message : 'Post not found');
          document.title = 'News | Vespera SMP';
        })
        .finally(() => setLoading(false));
      return;
    }

    setSelectedPost(null);
    document.title = 'News & Updates | Vespera SMP';
    api
      .getNews({ category, limit: 30 })
      .then((res) => setPosts(res.posts))
      .catch((err) => setError(err instanceof Error ? err.message : 'Failed to load news'))
      .finally(() => setLoading(false));
  }, [slug, category]);

  if (slug) {
    return (
      <div className="mx-auto max-w-4xl px-4 py-10 sm:px-6">
        <Link to="/news" className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-400 hover:text-white">
          <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" />
          <span>All News &amp; Events</span>
        </Link>

        {loading ? (
          <p className="py-12 text-center text-sm text-slate-400">Loading article…</p>
        ) : error || !selectedPost ? (
          <div className="mt-6 rounded-md border border-white/10 bg-[#0F131C] p-6 text-sm text-rose-300">
            {error || 'Article not found.'}
          </div>
        ) : (
          <article className="mt-6 rounded-md border border-white/10 bg-[#0F131C] p-6 sm:p-8">
            <div className="flex flex-wrap items-center gap-2">
              <Badge tone={selectedPost.category === 'event' ? 'amber' : 'emerald'}>{selectedPost.category}</Badge>
              {selectedPost.isPinned && <Badge tone="slate">Pinned</Badge>}
            </div>
            <h1 className="mt-4 text-3xl font-bold text-white">{selectedPost.title}</h1>
            <div className="mt-2 text-xs text-slate-400">
              By <span className="text-slate-200">{selectedPost.authorName}</span> •{' '}
              {formatDateTime(selectedPost.createdAt)}
            </div>

            {selectedPost.eventStartAt && (
              <div className="mt-4 inline-flex items-center gap-2 rounded border border-amber-500/30 bg-amber-500/10 px-3 py-1.5 text-xs text-amber-200">
                <Calendar className="h-3.5 w-3.5" aria-hidden="true" />
                <span>
                  Event Window: {formatDateTime(selectedPost.eventStartAt)}
                  {selectedPost.eventEndAt ? ` → ${formatDateTime(selectedPost.eventEndAt)}` : ''}
                </span>
              </div>
            )}

            <p className="mt-5 border-l-2 border-emerald-500/50 pl-4 text-sm italic text-slate-300">
              {selectedPost.summary}
            </p>

            <div className="mt-6 space-y-4 whitespace-pre-wrap text-sm leading-relaxed text-slate-200">
              {selectedPost.content}
            </div>
          </article>
        )}
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
      <div className="border-b border-white/[0.08] pb-6">
        <Badge tone="emerald">
          <Newspaper className="h-3 w-3" aria-hidden="true" />
          <span>Updates</span>
        </Badge>
        <h1 className="mt-3 text-3xl font-bold text-white">News, Patches &amp; Events</h1>
        <p className="mt-1 text-sm text-slate-400">Official server announcements and scheduled community events.</p>
      </div>

      <div className="mt-6 flex flex-wrap gap-2" role="group" aria-label="Filter announcements by category">
        {CATEGORIES.map((cat) => (
          <button
            key={cat}
            type="button"
            aria-pressed={category === cat}
            onClick={() => setCategory(cat)}
            className={`rounded border px-3.5 py-1.5 text-xs font-medium capitalize transition-colors ${
              category === cat
                ? 'border-emerald-500/40 bg-emerald-500/15 text-emerald-200'
                : 'border-white/10 bg-[#0F131C] text-slate-300 hover:border-white/20'
            }`}
          >
            {cat}
          </button>
        ))}
      </div>

      {error && (
        <div role="alert" className="mt-6 rounded border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      {loading ? (
        <p className="py-12 text-center text-sm text-slate-400">Loading announcements…</p>
      ) : posts.length === 0 ? (
        <div className="mt-8 rounded-md border border-white/[0.08] bg-[#0F131C] p-10 text-center text-sm text-slate-400">
          No posts found in this category.
        </div>
      ) : (
        <div className="mt-6 grid gap-4 md:grid-cols-2">
          {posts.map((post) => (
            <Link
              key={post.id}
              to={`/news/${encodeURIComponent(post.slug)}`}
              className="surface-card flex flex-col justify-between rounded-md border border-white/[0.08] bg-[#0F131C] p-5 transition-colors hover:border-emerald-500/40"
            >
              <div>
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <Badge tone={post.category === 'event' ? 'amber' : post.category === 'maintenance' ? 'rose' : 'emerald'}>
                      {post.category}
                    </Badge>
                    {post.isPinned && (
                      <Badge tone="slate">
                        <Pin className="h-3 w-3" aria-hidden="true" />
                        <span>Pinned</span>
                      </Badge>
                    )}
                  </div>
                  <span className="text-xs text-slate-500">{formatDateTime(post.createdAt)}</span>
                </div>
                <h2 className="mt-3 text-lg font-semibold text-white">{post.title}</h2>
                <p className="mt-2 text-sm leading-relaxed text-slate-400">{post.summary}</p>
              </div>

              <div className="mt-4 flex items-center justify-between border-t border-white/[0.06] pt-3 text-xs text-slate-400">
                <span>By {post.authorName}</span>
                <span className="font-medium text-emerald-300">Read more →</span>
              </div>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
