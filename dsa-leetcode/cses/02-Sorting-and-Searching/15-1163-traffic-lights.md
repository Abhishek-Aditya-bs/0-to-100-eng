# 15. Traffic Lights

> **CSES 1163** · [Task page](https://cses.fi/problemset/task/1163)
> **Difficulty** ★★★☆☆ · **Pattern** Offline reversal, gap merging
> **LeetCode cousin** Bricks Falling When Hit — LC 803 (same reverse-time trick)
> **Harness** FastIO required

## 1. The problem

A street runs from coordinate `0` to coordinate `x` with no traffic
lights on it. Lights are then switched on one at a time at given
positions. After **each** light appears, report the length of the
longest stretch of street that still has no light inside it.

**Input.** First line: `x` and `n`. Second line: `n` distinct
positions `p₁ … pₙ`.

**Output.** `n` integers on one line — the longest light-free stretch
after each of the `n` insertions.

| Quantity | Bound |
|---|---|
| Street length `x` | `1 ≤ x ≤ 10⁹` |
| Number of lights `n` | `1 ≤ n ≤ 2·10⁵` |
| Position `pᵢ` | `0 < pᵢ < x`, all distinct |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8 3
3 6 2

Output:
5 3 3
```

After `3`: pieces `[0,3]` and `[3,8]` → longest `5`. After `6`:
`3,3,2` → longest `3`. After `2`: `2,1,3,2` → longest still `3`.

## 2. What is really being asked

**The street is a set of gaps, not a set of lights.** Track the
multiset of gap lengths, not the positions. Inserting a light at `p`
performs exactly one edit on that multiset: delete the single gap
that contains `p`, insert the two pieces it splits into. The answer
is the maximum element of the multiset.

**Delete-max is the expensive half.** Inserting into a multiset and
keeping a running `max` is trivial. But the gap you *delete* may be
the current maximum, and then you need the next-largest — which a
plain variable cannot give you. That asymmetry is the whole problem.

**So flip time around.** Backwards, every insertion becomes a
removal, and removing a light **merges** two gaps instead of splitting
one. Merges only grow the maximum, so a running `max` is exact. When
deletion is hard and insertion is easy, reverse the timeline.

## 3. Brute force

**The honest first idea.** Keep the positions in a list. After each
insertion, sort the list, walk it once with `0` and `x` as sentinels,
and take the largest consecutive difference.

**Cost.** Time `O(n² log n)`, space `O(n)`.

```
n = 2·10⁵  ⇒  Σ k log k ≈ n²·log n / 2 ≈ 3.5·10¹¹ ops
Java does ~10⁸ simple ops/s  ⇒  ~1 hour  ⇒  TLE (limit 1.00 s)
```

Keeping the list sorted by insertion instead (`O(n)` shift, `O(n)`
rescan) still leaves `4·10¹⁰` operations, ~400 s. The `log` was never
the problem; the rescan is.

**The obvious repair, and why it is not enough.** A `TreeSet` of
positions finds the split in `O(log n)` and a
`TreeMap<Integer,Integer>` used as a multiset of gap lengths answers
with `lastKey()`. Correct, `O(n log n)` — but it boxes every key on
every operation, and the toolkit's budget table puts boxed
collections in a hot loop at `10⁷` ops/s, not `10⁸`.

## 4. Optimal approach

Sort the positions once. Lay them out with sentinels `0` and `x` at
the ends and link them into a doubly linked list. Then walk the
insertion order **backwards**, unlinking one node per step.

```
final state (all 3 lights in, x = 8), sorted with sentinels:

  slot:   0     1     2     3     4
  coord:  0 ─── 2 ─── 3 ─── 6 ─── 8
  gaps:      2     1     3     2        max = 3   ← answer[3]

unlink slot 1 (coord 2, the LAST light inserted):

  coord:  0 ─────────  3 ─── 6 ─── 8
  gaps:        3          3     2        max = 3   ← answer[2]
          └── merged 2+1 = 3 ──┘

unlink slot 3 (coord 6):

  coord:  0 ─────────  3 ───────── 8
  gaps:        3            5           max = 5   ← answer[1]
                       └── merged 3+2 ──┘
```

**Read it as:** removing a node splices its two neighbours together,
and the one new gap is the sum of the two it replaced — so the
maximum can only rise as we go backwards in time.

- "slot" — index in the sorted array, which is what `prev`/`next` hold
- `answer[k]` — the reply printed after the `k`-th insertion

**The steps.**

1. Read the positions into `p[0…n-1]` keeping their input order.
2. Pack each as `(long) p << 32 | i` and sort — one primitive sort
   gives you sorted coordinates *and* the original index of each.
3. Build `c[0…n+1]` with `c[0] = 0`, `c[n+1] = x`, and `rank[i]` =
   the slot where input-position `i` landed.
4. Initialise `prev[s] = s-1`, `next[s] = s+1`, and set `best` to the
   largest consecutive difference in `c`. That is `answer[n-1]`.
5. For `i = n-1` down to `1`: let `s = rank[i]`, `l = prev[s]`,
   `r = next[s]`. Splice `s` out, set `best = max(best, c[r] - c[l])`,
   and store `answer[i-1] = best`.
6. Print `answer` as one space-separated line.

**Invariant.** Before step `i` is unlinked, the list holds exactly
the lights `p₀ … pᵢ` plus both sentinels and `best` is their largest
gap — precisely the answer after insertion `i`.

**Why `best` never shrinks.** Each backward edit replaces adjacent
gaps `a, b` by the single gap `a + b ≥ max(a, b)`. Nothing shrinks and
nothing is destroyed without something larger replacing it, so a
monotone running maximum is exact.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int x = io.nextInt();
        int n = io.nextInt();

        long[] pk = new long[n];
        for (int i = 0; i < n; i++) {
            long p = io.nextInt();
            pk[i] = p << 32 | i;   // key = pos, payload = index
        }
        Arrays.sort(pk);           // primitives: no boxing

        int[] c = new int[n + 2];      // sorted coords + sentinels
        int[] rank = new int[n];       // input index -> slot
        c[0] = 0;
        c[n + 1] = x;
        for (int s = 1; s <= n; s++) {
            long v = pk[s - 1];
            c[s] = (int) (v >>> 32);
            rank[(int) v] = s;
        }

        int[] prev = new int[n + 2];
        int[] next = new int[n + 2];
        for (int s = 0; s <= n + 1; s++) {
            prev[s] = s - 1;
            next[s] = s + 1;
        }

        int best = 0;                  // all lights present
        for (int s = 1; s <= n + 1; s++) {
            best = Math.max(best, c[s] - c[s - 1]);
        }

        int[] ans = new int[n];
        ans[n - 1] = best;
        for (int i = n - 1; i >= 1; i--) {
            int s = rank[i];
            int l = prev[s], r = next[s];
            next[l] = r;               // splice s out
            prev[r] = l;
            best = Math.max(best, c[r] - c[l]);
            ans[i - 1] = best;         // answer one step earlier
        }

        StringBuilder out = new StringBuilder();
        for (int i = 0; i < n; i++) {
            out.append(ans[i]);
            out.append(i + 1 == n ? '\n' : ' ');
        }
        io.print(out);
        io.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Re-sort and rescan | `O(n² log n)` | `O(n)` | ~1 h, TLE |
| TreeSet + TreeMap multiset | `O(n log n)` boxed | `O(n)` | borderline TLE |
| Reverse + linked list | `O(n log n)` sort | `O(n)` | ~40 ms |

## 7. Gotchas

- **Print one line, not `n` lines.** The expected output is `n`
  integers separated by spaces. Building them in a `StringBuilder`
  also dodges toolkit trap 2 (`println` in a loop).
- **Both sentinels `0` and `x` are required.** Without them the
  first and last stretch of street vanish and the sample prints
  `3 3 3` instead of `5 3 3`.
- **`ans[n-1]` is set before the loop.** The loop emits the answer for
  step `i-1`, so it stops at `i = 1`: the all-lights-present state is
  the loop's starting condition, not one of its outputs.
- **Use `>>> 32` to unpack.** Positions stay under `10⁹` so the sign
  bit is clear either way here, but `>>>` is the habit that survives
  a key reaching `2³¹`.
- **`x ≤ 10⁹` fits an `int` and nothing is accumulated across
  lights**, so this is a rare file with no `long` in it. Do not
  pattern-match "CSES ⇒ long" without checking.

## 8. Interview angle

- **What is probed:** do you notice that "the hard operation is
  delete-max" is a signal to reverse the timeline? Most candidates
  reach for a heap with lazy deletion. Reversing is cleaner, and
  saying *why* it works — merges are monotone — is the signal.
- **The follow-up:** "now lights can also be switched **off**."
  Reversal dies the moment the stream is not append-only and you are
  forced back to `TreeSet` + gap multiset. Producing both, and saying
  which constraint permits which, is the senior answer.
- **Transfers to:** LC 803 (Bricks Falling When Hit) and LC 1970
  (Last Day Where You Can Still Cross) — both are "process the
  removals backwards so they become unions". LC 352 (Data Stream as
  Disjoint Intervals) is the forward `TreeMap` version.
