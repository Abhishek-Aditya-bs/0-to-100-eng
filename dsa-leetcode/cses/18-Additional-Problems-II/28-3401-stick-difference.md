# 28. Stick Difference

> **CSES 3401** · [Task page](https://cses.fi/problemset/task/3401)
> **Difficulty** ★★★★★ · **Pattern** Piece-length window + heap greedies
> **LeetCode cousin** none — pure CP (half of it is Split Array, 410)
> **Harness** FastIO required

---

## 1. The problem

`n` sticks of lengths `a₁ … aₙ`. For **each** `k = 1 … m` make exactly
`k` cuts (so `n + k` sticks), every piece a positive integer, and
minimise `longest − shortest`. Print all `m` answers.

**Input** — line 1: `n` and `m`. Line 2: `a₁ … aₙ`.

**Output** — one line with `m` integers, the answer for `k = 1 … m`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `aᵢ` | `1 ≤ aᵢ ≤ 10⁹` |
| Time limit | 1.00 s |

**Example**

```
Input        Output
3 3          2 1 2
7 3 2
```

For `k = 1`, cut the `7` into `3` and `4`: lengths `[3,4,3,2]`, spread
`2`. The answers are **not monotone** — `k = 3` is worse than `k = 2`,
because "exactly `k`" forbids stopping early.

---

## 2. What is really being asked

**First, every stick is cut evenly.** If stick `aᵢ` becomes `pᵢ` pieces,
the even split gives `⌊aᵢ/pᵢ⌋` and `⌈aᵢ/pᵢ⌉`; any uneven split has a
larger maximum *and* a smaller minimum, so it never helps. A solution
is therefore just a vector `(p₁ … pₙ)`, `pᵢ ≥ 1`, `Σpᵢ = T = n + k`:

```
answer(T) = min over Σpᵢ = T of
              ( max ⌈aᵢ/pᵢ⌉  −  min ⌊aᵢ/pᵢ⌋ )
```

**Read it as:** pick a piece count per stick; the longest piece is the
worst ceiling, the shortest the worst floor (`T` = total pieces).

**Second, flip it into a window.** Rather than choose `pᵢ`, choose the
band `[L, H]` every piece must land in and minimise `H − L`. Stick
`aᵢ` fits the band iff some `pᵢ` satisfies

```
⌈aᵢ/pᵢ⌉ ≤ H  and  ⌊aᵢ/pᵢ⌋ ≥ L
   ⇔    pᵢ ≥ ⌈aᵢ/H⌉  and  pᵢ ≤ ⌊aᵢ/L⌋
```

**Read it as:** a small maximum forces *many* pieces, a large minimum
forces *few*; the band works for a stick when those demands leave room
for one integer `pᵢ`. Add the budget `Σ⌈aᵢ/H⌉ ≤ T ≤ Σ⌊aᵢ/L⌋`; since
each `pᵢ` ranges over an interval, every `T` in between is reachable.

---

## 3. Brute force

Enumerate every piece vector: `C(T−1, n−1)` of them, which at
`n = 10⁵, T = 3·10⁵` is past `10⁸⁰⁰⁰⁰`. Not a starting point.

**The obvious repair is both too slow and wrong.** The halves look
independent: binary-search the smallest max `Hmin(T)` with
`Σ⌈aᵢ/H⌉ ≤ T`, the largest min `Λ(T)` with `Σ⌊aᵢ/L⌋ ≥ T`, subtract.
That is `2·10⁵ · 10⁵ · 30 = 6·10¹¹` ops — TLE by four orders — **and it
is wrong**. Take `a = [12, 7]`, `k = 2`, `T = 4`: `Hmin(4) = 6`,
`Λ(4) = 4`, suggesting `2`. The real answer is `3`:

```
(p₁,p₂) = (1,3): 12 | 3,2,2   ⇒ 12 − 2 = 10
(p₁,p₂) = (2,2):  6,6 | 4,3   ⇒  6 − 3 =  3
(p₁,p₂) = (3,1):  4,4,4 | 7   ⇒  7 − 4 =  3
```

**Read it as:** each bound is attainable, but never by the *same* piece
vector — `Hmin = 6` needs stick 7 halved (min `3`), `Λ = 4` needs it
whole (max `7`). Shipping the subtraction is a wrong answer, not a TLE.

---

## 4. Optimal approach

The trap is per-stick, so look at one stick's reachable bands:

```
stick a = 7, even splits

  p   : 1   2   3   4   5   6   7
  min : 7   3   2   1   1   1   1
  max : 7   4   3   2   2   2   1

band [4,6]?  p=1 → max 7 > 6 ;  p=2 → min 3 < 4
             ⇒ stick 7 cannot live inside [4,6] at all
```

**Step 1 — fix the maximum `H`; the best minimum follows.** Stick `i`
needs at least `⌈aᵢ/H⌉` pieces, and taking exactly that many maximises
its own smallest piece, so the best global minimum is

```
Lind(H) = min over i of  ⌊ aᵢ / ⌈aᵢ/H⌉ ⌋
```

**Read it as:** give every stick the fewest pieces its ceiling allows;
the weakest stick's floor is then the best global minimum for that `H`.
`Lind` is non-decreasing, because a bigger `H` never forces more pieces.

**Step 2 — the budget caps the minimum separately.** `min ≥ L` needs
`Σ⌊aᵢ/L⌋ ≥ T`, and it needs `L ≤ min aᵢ` so that every stick yields at
least one piece. Write `cap(T) = min( Λ(T), min aᵢ )`.

**Step 3 — combine.** For any `H ≥ Hmin(T)` the budget `Σ⌈aᵢ/H⌉ ≤ T`
holds, and the largest usable minimum is `min(Lind(H), cap(T))`. Every
feasible pair is of this shape, so the formula is exact:

```
answer(T) = min over H ≥ Hmin(T) of
              ( H − min( Lind(H), cap(T) ) )
```

**Read it as:** raising the ceiling beyond `Hmin` is worth it only if it
unlocks a bigger floor — precisely what the `[12,7]` case needed.

**Step 4 — the scan over `H` is a handful of steps.** `Lind` is a step
function that changes only when the binding stick's piece count drops,
so between breakpoints `H − min(Lind, cap)` only grows. Jump straight
to the binding stick's next breakpoint `⌈a_j/(p_j−1)⌉`, and stop when
`Lind(H) ≥ cap` (nothing left to unlock) or when `H − cap` already
exceeds the best so far. On adversarial inputs this runs 1–3 times.

**Step 5 — all `Hmin(T)` in one sweep.** Max-heap greedy: start
`pᵢ = 1` and `k` times give one more piece to the stick with the
largest current `⌈aᵢ/pᵢ⌉`; the heap top after `k` steps is `Hmin(n+k)`.
*Why:* the greedy splits a stick only while it is the maximum, so
`pᵢ ≤ ⌈aᵢ/H⌉` for the resulting `H`; summing gives `T ≤ Σ⌈aᵢ/H⌉ ≤ T`,
forcing equality, so no smaller maximum exists.

**Step 6 — all `Λ(T)` in one sweep.** `Σ⌊aᵢ/L⌋ ≥ T` says "at least `T`
members of the multiset `{⌊aᵢ/j⌋ : j ≥ 1}` are `≥ L`", so `Λ(T)` is the
**`T`-th largest** member. Each stick's stream `aᵢ, ⌊aᵢ/2⌋, …` already
descends, so one max-heap `k`-way merge popped `n + m` times yields
every `Λ(T)`.

**Step 7 — `Lind(H)` in `O(√T · log n)`.** Sort `a`. Sticks sharing a
piece count `p` are exactly those in `((p−1)H, pH]`, and inside that
bucket `⌊aᵢ/p⌋` is smallest for the *smallest* `aᵢ` — so walk the
sorted array one bucket at a time. Non-empty buckets carry distinct
`p ≥ 1` and `Σ⌈aᵢ/H⌉ ≤ T`, so `1 + 2 + … + B ≤ T` and `B ≤ √(2T) ≈ 775`.

**Invariant.** `best` always holds the minimum of `H − min(Lind(H),
cap)` over the ceilings examined, and every unexamined ceiling is
provably no better.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int n;
    static int[] a;                    // sorted ascending

    // min over i of floor(a[i]/ceil(a[i]/H)), packed with the stick
    // that attains it:  (minFloor << 20) | index
    static long lind(int H) {
        int best = Integer.MAX_VALUE, who = 0, i = 0;
        while (i < n) {
            int p = (a[i] + H - 1) / H;      // pieces it needs
            int f = a[i] / p;                // its smallest piece
            if (f < best) { best = f; who = i; }
            long lim = (long) p * H;         // bucket ends here
            int lo = i + 1, hi = n;          // skip the rest of it
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (a[mid] <= lim) lo = mid + 1; else hi = mid;
            }
            i = lo;
        }
        return ((long) best << 20) | who;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();
        Arrays.sort(a);
        int minA = a[0];

        // hmin[k] = smallest max achievable with n+k pieces
        int[] hmin = new int[m + 1], pc = new int[n];
        Heap h = new Heap(n + 2);
        for (int i = 0; i < n; i++) { pc[i] = 1; h.push(a[i], i); }
        hmin[0] = (int) (h.peek() >>> 20);
        for (int k = 1; k <= m; k++) {
            int i = (int) (h.pop() & 0xFFFFF);
            pc[i]++;
            h.push((a[i] + pc[i] - 1) / pc[i], i);
            hmin[k] = (int) (h.peek() >>> 20);
        }

        // lam[T] = T-th largest of the multiset { a[i]/j : j >= 1 }
        int[] lam = new int[n + m + 1], jc = new int[n];
        Heap g = new Heap(n + 2);
        for (int i = 0; i < n; i++) { jc[i] = 1; g.push(a[i], i); }
        for (int t = 1; t <= n + m; t++) {
            long top = g.pop();
            lam[t] = (int) (top >>> 20);
            int i = (int) (top & 0xFFFFF);
            int nv = a[i] / ++jc[i];
            if (nv > 0) g.push(nv, i);
        }

        int prevH = -1, prevC = -1;
        long prevAns = 0;
        for (int k = 1; k <= m; k++) {
            int hm = hmin[k], cap = Math.min(lam[n + k], minA);
            if (hm != prevH || cap != prevC) {
                long best = Long.MAX_VALUE;
                int H = hm;
                while (true) {
                    long pk = lind(H);
                    int f = (int) (pk >>> 20);
                    int who = (int) (pk & 0xFFFFF);
                    best = Math.min(best, H - Math.min(f, cap));
                    if (f >= cap || H - cap >= best) break;
                    int p = (a[who] + H - 1) / H;
                    if (p <= 1) break;
                    H = (a[who] + p - 2) / (p - 1);  // next step
                }
                prevH = hm; prevC = cap; prevAns = best;
            }
            io.print(prevAns);
            io.print(k == m ? '\n' : ' ');
        }
        io.flush();
    }

    // max-heap of packed longs, no boxing (toolkit trap 7)
    static class Heap {
        private final long[] q;
        private int sz = 0;
        Heap(int cap) { q = new long[cap]; }

        void push(int val, int idx) {
            int i = sz++;
            q[i] = ((long) val << 20) | idx;
            while (i > 0 && q[(i - 1) >> 1] < q[i]) {
                int p = (i - 1) >> 1;
                long t = q[p]; q[p] = q[i]; q[i] = t;
                i = p;
            }
        }

        long peek() { return q[0]; }

        long pop() {
            long top = q[0];
            q[0] = q[--sz];
            for (int i = 0; ; ) {
                int l = 2 * i + 1, r = l + 1, b = i;
                if (l < sz && q[l] > q[b]) b = l;
                if (r < sz && q[r] > q[b]) b = r;
                if (b == i) return top;
                long t = q[b]; q[b] = q[i]; q[i] = t;
                i = b;
            }
        }
    }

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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void print(Object o) { sb.append(o); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Verdict at max n |
|---|---|---|
| Enumerate piece vectors | `C(T−1,n−1)` | astronomically dead |
| Independent min/max search | `O(mn log a)` | TLE **and** wrong |
| Heaps + breakpoint scan | `O((n+m)(log n + √T))` | ~0.17 s |

The `√T` factor is the bucket walk inside `Lind`; memoising on
`(Hmin, cap)` removes it whenever consecutive `k` share both.

---

## 7. Gotchas

- **Do not ship `Hmin(T) − Λ(T)`.** It is the natural answer, it passes
  the sample, and it is wrong — `a = [12,7]`, `k = 2` gives `2` instead
  of `3`. Keep that test next to the code.
- **`L ≤ min aᵢ` is a real constraint.** Without it `Σ⌊aᵢ/L⌋ ≥ T` can
  hold while the shortest stick contributes zero pieces, which is not a
  legal division; `a = [10, 1]`, `T = 3` is the trap case.
- **`p * H` overflows `int`** — bucket bounds reach `⌈a/H⌉ · H ≈ 2·10⁹`,
  so cast to `long` (toolkit trap 3).
- **The answers are not monotone in `k`.** The sample prints `2 1 2`.
  Any two-pointer that assumes monotonicity will drift silently.
- **Do not use boxed heaps** — two heaps popped `3·10⁵` times each is
  exactly where boxing costs the second (trap 7). Pack
  `(value << 20) | index` into a `long[]` heap. Also test `n = 1` and a
  stick of length `1`, which can never be cut.

---

## 8. Interview angle

- The probe is **"why doesn't min-of-max minus max-of-min work?"** If
  you can produce `[12,7]` from memory you have shown the one thing
  that separates a correct solution from a plausible one here.
- The follow-up is **"how do you get all `m` answers, not one?"** — the
  two heap sweeps, both resting on the same rewrite: a threshold
  condition `Σf(aᵢ,L) ≥ T` is "the `T`-th largest element of a
  multiset", i.e. a `k`-way merge.
- The deepest question is **"bound your scan"**: monotonicity of `Lind`
  plus the `H − cap ≥ best` cutoff. An unbounded `H++` loop runs `10⁹`
  iterations on a few big sticks. This transfers to LeetCode 410, 875
  and 1011 — "binary search the answer on a piece-count threshold",
  of which this is the two-sided version.
