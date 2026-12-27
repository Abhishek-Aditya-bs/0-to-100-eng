# 10. School Excursion

> **CSES 1706** · [Task page](https://cses.fi/problemset/task/1706)
> **Difficulty** ★★★☆☆ · **Pattern** DSU sizes, bitset subset sum
> **LeetCode cousin** Partition Equal Subset Sum (416)
> **Harness** FastIO required

---

## 1. The problem

`n` children each go to one of two destinations, Korkeasaari or
Kirjasto. `m` wishes are given: each wish names two children who insist
on going to the **same** place. For every `i` from `1` to `n`, decide
whether exactly `i` children can end up at Korkeasaari.

**Input** — line 1: `n` and `m`. Then `m` lines, each a pair `a b`.

**Output** — a bit string of length `n`; character `i` (one-indexed) is
`1` if exactly `i` children at Korkeasaari is possible.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `0 ≤ m ≤ 10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
5 3          10011
1 2
2 3
1 5
```

Children `1, 2, 3, 5` are chained together (size `4`) and child `4` is
alone (size `1`). The reachable totals are `0, 1, 4, 5`, so positions
`1`, `4`, `5` are `1` and the rest `0`.

---

## 2. What is really being asked

**Classification first.** Two standard techniques bolted together:
**union-find** to collapse the wishes, then **subset sum** over the
block sizes. The children stop existing after step one.

**The wishes are an equivalence relation.** "Same place" is reflexive,
symmetric and transitive, so a connected component of the wish graph
moves as one block, contributing either `s` children or `0`. Nothing
else is possible and nothing is forbidden — the destinations are
interchangeable, so no component is ever pinned.

**So the question is a knapsack.** Given block sizes `s₁ … s_C` summing
to `n`, which totals are reachable? That is **subset-sum
reachability** — a boolean table, not a counting DP, which is what lets
a bitset do the work 64 bits at a time.

**The one trap** is that `C` can be `10⁵` (`m = 0` makes every child its
own block). The saving observation: the sizes sum to `n`, so there are
at most `O(√n)` **distinct** sizes, since `1 + 2 + … + k ≤ n` forces
`k ≤ √(2n) ≈ 450`.

---

## 3. Brute force

**The honest first idea.** Enumerate every subset of components and mark
its total. Time `O(2^C)`, space `O(n)`.

```
m = 0  ⇒  C = n = 10⁵ components  ⇒  2^(10⁵) subsets
```

**The textbook fix is the `boolean[]` DP:** for each component, sweep
the reachable array downwards and OR in the shifted copy — `O(n · C)`:

```
n · C = 10⁵ × 10⁵ = 10¹⁰ boolean writes  ⇒  ~100 s  ⇒  TLE
10¹⁰ / 64 ≈ 1.6·10⁸ word ops with a bitset  ⇒  0.3-0.5 s
```

**Read it as:** packing into `long`s divides the work by 64 and lands
just inside the limit — on the input (`m = 0`) that is easiest to
generate. Grouping the equal sizes drops the same work to about `10⁷`,
which is the version worth writing.

---

## 4. Optimal approach

```
wishes 1-2, 2-3, 1-5  →  union-find  →  blocks

   ┌─────────────────┐     ┌─────┐
   │  1 ─ 2 ─ 3      │     │  4  │
   │  └── 5          │     └─────┘
   └─────────────────┘     size 1
        size 4

subset sums of the multiset {4, 1}:

   bit index   0  1  2  3  4  5
   start       1  0  0  0  0  0      (only total 0 is reachable)
   |= <<4      1  0  0  0  1  0
   |= <<1      1  1  0  0  1  1
                  ▲        ▲  ▲
   print indices 1..5   →  1 0 0 1 1
```

**Read it as:** `dp |= dp << s` is "every total already reachable is
still reachable, and each one shifted up by `s` becomes reachable too".

1. Union every wish pair with union-by-size and path halving.
2. Bucket the roots: `cnt[s]` = how many components have size exactly
   `s`. At most `√(2n)` buckets are non-empty.
3. **Binary splitting.** A bucket with `c` copies of size `s` is
   replaced by items of weight `s·1, s·2, s·4, …` (last one trimmed),
   `⌈log₂(c+1)⌉` items in all. Any number of copies from `0` to `c` is
   still expressible, so reachability is unchanged.
4. For each item of weight `w`, do `dp |= dp << w` over the `long[]`,
   iterating words **downwards** so a word is never read after being
   updated.
5. Emit `dp` bits `1 … n` as characters.

**Invariant.** After processing some set of items, bit `t` of `dp` is
set exactly when `t` is a sum of a sub-collection of the component sizes
seen so far — bit `0` starts set and is never cleared.

**Why binary splitting is correct.** Every `0 ≤ x ≤ c` is a subset sum
of `1, 2, 4, …, 2^{k−1}` plus the trimmed remainder — the standard
bounded-knapsack decomposition — so the reachable set is unchanged.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] par, sz;

    static int find(int x) {
        while (par[x] != x) {
            par[x] = par[par[x]];        // path halving
            x = par[x];
        }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        par = new int[n + 1];
        sz = new int[n + 1];
        for (int i = 1; i <= n; i++) { par[i] = i; sz[i] = 1; }

        for (int e = 0; e < m; e++) {
            int a = find(io.nextInt()), b = find(io.nextInt());
            if (a != b) {
                if (sz[a] < sz[b]) { int t = a; a = b; b = t; }
                par[b] = a;
                sz[a] += sz[b];
            }
        }

        int[] cnt = new int[n + 1];   // #blocks of each size
        for (int i = 1; i <= n; i++)
            if (find(i) == i) cnt[sz[i]]++;

        int words = (n >> 6) + 1;
        long[] dp = new long[words];
        dp[0] = 1L;                       // total 0 is reachable
        for (int s = 1; s <= n; s++) {
            int c = cnt[s];
            for (int k = 1; c > 0; k <<= 1) {   // binary splitting
                int take = Math.min(k, c);
                c -= take;
                shiftOr(dp, s * take, words);   // s*take <= n
            }
        }

        StringBuilder sb = new StringBuilder(n);
        for (int i = 1; i <= n; i++)
            sb.append((dp[i >> 6] >>> (i & 63) & 1) != 0 ? '1' : '0');
        io.println(sb);
        io.flush();
    }

    // dp |= dp << w, in place, high words first
    static void shiftOr(long[] dp, int w, int words) {
        int ws = w >> 6, bs = w & 63;
        if (bs == 0) {
            for (int i = words - 1; i >= ws; i--) dp[i] |= dp[i - ws];
        } else {
            for (int i = words - 1; i >= ws; i--) {
                long v = dp[i - ws] << bs;
                if (i - ws > 0) v |= dp[i - ws - 1] >>> (64 - bs);
                dp[i] |= v;
            }
        }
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Subsets of blocks | `O(2^C)` | `O(n)` | hopeless |
| `boolean[]` DP | `O(n·C)` | `O(n)` | 10¹⁰ — TLE |
| Bitset, per block | `O(n·C/64)` | `O(n/64)` | 1.6·10⁸ — risky |
| Bitset + grouping | `O(n√n log n / 64)` | `O(n/64)` | ~10⁷ — AC |

Union-find adds `O((n+m)·α)` — noise next to the knapsack.

---

## 7. Gotchas

- **Output has no `0` position.** Bit `0` is always set but the string
  starts at index `1`; printing it shifts every answer by one.
- **Shift the words downwards.** `dp |= dp << w` written low-to-high
  re-reads words you just wrote and lets one block be used many times —
  it silently becomes an unbounded knapsack.
- **`>>> (64 − bs)` must be guarded by `bs != 0`.** Java's shift uses
  only the low 6 bits of the count, so `x >>> 64` is `x`, not `0`, and a
  size that is a multiple of `64` corrupts the whole table.
- **`s · take` cannot overflow** — a bucket's sizes sum to at most `n`.
  But shifting once by `s · cnt[s]` instead of splitting is a different,
  wrong algorithm: it forces all-or-nothing on the whole bucket.
- **`m = 0` is the worst case, not the easiest**: `10⁵` singleton
  blocks, which is exactly what grouping by size is for. The output is
  also symmetric (`i` reachable ⇔ `n − i` reachable) — a free self-check.

---

## 8. Interview angle

- **The probe is recognising the two-phase shape**: "collapse the
  constraints with DSU, then knapsack over the collapsed sizes". Name
  both phases before writing anything.
- **The expected follow-up: "print one valid assignment for a given
  `i`."** Re-run the DP recording which item first set each bit, then
  walk back — the standard subset-sum reconstruction.
- **The `√n` distinct-sizes argument is what they are testing.** It
  turns "10⁵ items" into "450 buckets", and it reappears in coin
  problems and in *k*-th smallest sums.
- Transfers to LeetCode 416 (Partition Equal Subset Sum) and 1049 (Last
  Stone Weight II); the bitset is the standard Java speedup for both.
