import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, api } from '../src/api/client';
import type { GistarResponse } from '../src/api/types';

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('api.getGistar', () => {
  it('builds the query string and returns the typed body', async () => {
    const body: GistarResponse = {
      window: 'last36m',
      variable: 'n_fatal',
      alpha: 0.05,
      totalTests: 15,
      provenance: null,
      cells: [],
    };
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(body));
    vi.stubGlobal('fetch', fetchMock);

    const res = await api.getGistar({ window: 'last36m', variable: 'n_fatal', limit: 500 });

    expect(res.totalTests).toBe(15);
    const url = fetchMock.mock.calls[0]![0] as string;
    expect(url).toContain('/api/v1/hotspots/gistar');
    expect(url).toContain('window=last36m');
    expect(url).toContain('variable=n_fatal');
    expect(url).toContain('limit=500');
  });

  it('omits empty optional params', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ cells: [] }));
    vi.stubGlobal('fetch', fetchMock);
    await api.getGistar({ window: '2024', variable: 'n_injury' });
    const url = fetchMock.mock.calls[0]![0] as string;
    expect(url).not.toContain('borough');
    expect(url).not.toContain('limit');
  });
});

describe('api.getGistarLayer', () => {
  it('hits /gistar/layer with window+variable and no limit', async () => {
    const body = {
      window: 'last36m',
      variable: 'n_fatal',
      totalTests: 7621,
      provenance: null,
      cells: [{ cellId: '892a100ded7ffff', z: 3.6, p: 0.000318, significant: true, hotspot: true }],
    };
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(body));
    vi.stubGlobal('fetch', fetchMock);

    const res = await api.getGistarLayer({ window: 'last36m', variable: 'n_fatal' });

    expect(res.totalTests).toBe(7621);
    expect(res.cells[0]!.hotspot).toBe(true);
    const url = fetchMock.mock.calls[0]![0] as string;
    expect(url).toContain('/api/v1/hotspots/gistar/layer');
    expect(url).toContain('window=last36m');
    expect(url).toContain('variable=n_fatal');
    expect(url).not.toContain('limit'); // the layer is uncapped
  });
});

describe('error normalisation', () => {
  it('maps 400 to a bad-request ApiError with the problem detail', async () => {
    vi.stubGlobal(
      'fetch',
      vi
        .fn()
        .mockResolvedValue(
          jsonResponse(
            { title: 'Bad Request', detail: 'limit 999 exceeds the maximum', status: 400 },
            400,
          ),
        ),
    );
    await expect(
      api.getGistar({ window: 'last36m', variable: 'n_fatal', limit: 999 }),
    ).rejects.toMatchObject({
      kind: 'bad-request',
      status: 400,
      detail: 'limit 999 exceeds the maximum',
    });
  });

  it('maps 404 to a not-found ApiError', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(jsonResponse({ detail: 'Cell not found' }, 404)),
    );
    await expect(
      api.getCellGistar({ cellId: '892afffffffffff', window: 'last36m', variable: 'n_fatal' }),
    ).rejects.toMatchObject({ kind: 'not-found', status: 404 });
  });

  it('maps a thrown fetch to a network ApiError', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));
    const err = await api.getFreshness().catch((e: unknown) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect((err as ApiError).kind).toBe('network');
  });
});
