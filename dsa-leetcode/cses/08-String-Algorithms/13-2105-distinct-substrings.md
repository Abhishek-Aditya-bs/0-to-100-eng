# 13. Distinct Substrings

> **CSES 2105** · [Task page](https://cses.fi/problemset/task/2105)
> **Difficulty** ★★★★★ · **Pattern** Suffix array + LCP subtraction
> **LeetCode cousin** Number of Distinct Substrings in a String
> (LC 1698) — identical question at `n ≤ 500`, where `O(n²)` passes
> **Harness** FastIO required

---

## 1. The problem

Given one string of length `n`, count how many **distinct** non-empty
substrings it has. Two occurrences of the same text count once.

**Input.** One line: a string of `n` lowercase letters.
**Output.** One integer.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| Alphabet | `a`–`z` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
abaa

Output
8
```

The eight are `a`, `b`, `aa`, `ab`, `ba`, `aba`, `baa`, `abaa`. The
string has `4·5/2 = 10` substrings by position, so exactly two of them
are repeats (`a` occurs three times, contributing two duplicates).

---

## 2. What is really being asked

**Every substring is a prefix of some suffix.** That sentence turns a
two-dimensional object (all `i ≤ j` windows) into a one-dimensional
one: list the prefixes of each of the `n` suffixes and you have listed
every substring exactly once per occurrence.

**Sorting the suffixes makes the duplicates adjacent.** If a string `t`
is a prefix of several suffixes, those suffixes form one contiguous
block in sorted order. So a prefix of the `i`-th sorted suffix is new
if and only if it is longer than `lcp(sa[i−1], sa[i])`.

**Name it: suffix array plus LCP array, then subtract.** Count all
`n(n+1)/2` prefixes-of-suffixes, then remove the ones already seen —
which is the sum of the LCPs of adjacent sorted suffixes.

---

## 3. Brute force

**The honest first idea:** push every substring into a `HashSet` and
print its size. `s.substring(i, j)` for all pairs.

**Cost.** Time `O(n²)` substrings, each costing `O(n)` to copy and
hash, space `O(n²)` characters.

```
n = 10⁵  ⇒  n²/2 = 5 × 10⁹ substrings, avg length ~n/3
        ⇒  ~10¹⁴ bytes of copying  ⇒  MLE long before TLE
```

**Read it as:** you cannot even *store* the answer as strings; the
answer itself can be `5·10⁹`, which already tells you the algorithm
must count without enumerating.

**The clean conceptual version is the suffix trie:** insert all `n`
suffixes and the count of non-root nodes *is* the answer, since
root-to-node paths are exactly the distinct substrings — but that is
still `Θ(n²)` nodes. The suffix array counts them without building
them.

---

## 4. Optimal approach

Append a sentinel `#` smaller than every letter, then sort the `n+1`
cyclic shifts by **doubling**: sort by the first character, then use
those ranks as keys to sort by the first 2, then 4, 8 … characters.
Each round is two counting sorts, so a round is `O(n)` and there are
`log n` rounds.

```
s = a b a a #      (# = 0, smaller than every letter)

h = 1   rank by one character:   #=0  a=1  b=2
        c = [1, 2, 1, 1, 0]

h = 2   the key of position i is the PAIR (c[i], c[i+1])
        i     :   0     1     2     3     4
        pair  : (1,2) (2,1) (1,1) (1,0) (0,1)
        sorted:   4  <  3  <  2  <  0  <  1     ← this is sa
```

Drop the sentinel suffix and walk the sorted list with Kasai:

```
rank  suffix (start, 1-indexed)   lcp with previous   new prefixes
 0    a        (4)                 –                  1
 1    aa       (3)                 1                  2 − 1 = 1
 2    abaa     (1)                 1                  4 − 1 = 3
 3    baa      (2)                 0                  3 − 0 = 3
                                          total  =  8
```

**The steps.**

1. Build `sa` by doubling + radix sort — `O(n log n)`, then `rank`,
   its inverse.
2. Kasai: scan `i = 0 … n−1` in *text* order, not sorted order,
   comparing suffix `i` with its successor in sorted order, carrying
   `k` across iterations.
3. Answer:

```
distinct = n(n+1)/2 − Σ lcp[i]
```

**Read it as:** every substring counted once per occurrence, minus
every repeat, counted once per repeat.

- `n(n+1)/2` — number of (start, end) pairs, i.e. prefixes of suffixes
- `lcp[i]` — longest common prefix of the `i`-th and `(i+1)`-th
  suffixes in sorted order

**Why Kasai is linear.** If suffix `i` shares `k` characters with its
successor, suffix `i+1` shares at least `k − 1` with its own — chop the
first character off both and `k − 1` still match. So `k` drops by at
most 1 per step while total increments are `≤ 2n`.

**Invariant.** On reaching text position `i`, `k` is a valid lower
bound for `lcp` at `rank[i]`, so no comparison is ever repeated.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] raw = new byte[100005];
        int n = io.nextToken(raw);
        int[] s = new int[n + 1];
        for (int i = 0; i < n; i++) s[i] = raw[i] - 'a' + 1;
        s[n] = 0;                    // sentinel: smaller than all
        int[] sa = suffixArray(s, n + 1);

        // rank over the n real suffixes (sa[0] is the sentinel)
        int[] rank = new int[n];
        for (int i = 0; i < n; i++) rank[sa[i + 1]] = i;

        long ans = (long) n * (n + 1) / 2;   // all substrings
        int k = 0;                            // Kasai
        for (int i = 0; i < n; i++) {
            if (rank[i] == n - 1) { k = 0; continue; }
            int j = sa[rank[i] + 2];          // next suffix in order
            while (i + k < n && j + k < n
                    && s[i + k] == s[j + k]) k++;
            ans -= k;                         // shared prefix = dupes
            if (k > 0) k--;
        }
        io.println(ans);
        io.flush();
    }

    // cyclic-shift doubling with radix sort, O(m log m)
    static int[] suffixArray(int[] s, int m) {
        int alpha = 27;
        int[] p = new int[m], c = new int[m];
        int[] pn = new int[m], cn = new int[m];
        int[] cnt = new int[Math.max(alpha, m) + 1];
        for (int i = 0; i < m; i++) cnt[s[i]]++;
        for (int i = 1; i < alpha; i++) cnt[i] += cnt[i - 1];
        for (int i = 0; i < m; i++) p[--cnt[s[i]]] = i;
        int cls = 1;
        for (int i = 1; i < m; i++) {
            if (s[p[i]] != s[p[i - 1]]) cls++;
            c[p[i]] = cls - 1;
        }
        for (int h = 1; h < m && cls < m; h <<= 1) {
            for (int i = 0; i < m; i++) {
                pn[i] = p[i] - h;
                if (pn[i] < 0) pn[i] += m;
            }
            Arrays.fill(cnt, 0, cls, 0);
            for (int i = 0; i < m; i++) cnt[c[pn[i]]]++;
            for (int i = 1; i < cls; i++) cnt[i] += cnt[i - 1];
            for (int i = m - 1; i >= 0; i--)
                p[--cnt[c[pn[i]]]] = pn[i];
            cn[p[0]] = 0;
            cls = 1;
            for (int i = 1; i < m; i++) {
                int x = p[i], y = p[i - 1];
                int xh = x + h < m ? x + h : x + h - m;
                int yh = y + h < m ? y + h : y + h - m;
                if (c[x] != c[y] || c[xh] != c[yh]) cls++;
                cn[x] = cls - 1;
            }
            int[] t = c; c = cn; cn = t;
        }
        return p;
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
        int nextToken(byte[] dst) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int m = 0;
            while (c > ' ') { dst[m++] = (byte) c; c = read(); }
            return m;
        }
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| `HashSet` of substrings | `O(n³)` | `O(n²)` | MLE at `n = 10⁴` |
| Suffix trie | `O(n²)` | `O(n²)` | `5·10⁹` nodes — MLE |
| Comparator sort of suffixes | `O(n log²n)` boxed | `O(n)` | risky — TLE |
| **Suffix array + Kasai** | `O(n log n)` | `O(n)` | `~0.2 s` — AC |
| Suffix automaton | `O(26n)` | `O(26n)` | AC, also fine |

The SAM alternative sums `len[v] − len[link[v]]` over all states: each
state contributes exactly the distinct substrings it represents.

---

## 7. Gotchas

- **`n(n+1)/2` overflows `int`** at `n ≈ 65 536`. Write
  `(long) n * (n + 1) / 2` — casting *after* the multiply is the
  classic silent wrong answer (toolkit trap 3).
- **The sentinel is not decoration.** Sorting cyclic shifts equals
  sorting suffixes only when a unique smallest character terminates
  the string; without it `aa` compares against a wrap-around.
- **Never reset `k` to 0 inside Kasai** except at the last suffix.
  Resetting it is still correct but becomes `O(n²)` on `aaaa…a`.
- **Clear only the first `cls` counters** per doubling round, and keep
  the class arrays as `int[]` — a `Comparator<Integer>` suffix sort is
  `O(n log²n)` with boxing and will not finish in 1 s.
- `sa[0]` is the sentinel suffix, so the real suffixes live at
  `sa[1 … n]`; the off-by-one in `sa[rank[i] + 2]` is deliberate.

---

## 8. Interview angle

- **The probe is whether you know substrings are prefixes of
  suffixes.** Say that first; everything else is the follow-up.
- **Expect "prove the subtraction is exact".** Suffixes sharing a
  prefix `t` are contiguous in sorted order, so `t` is charged to the
  first suffix of that block and removed from every later one once.
- **The natural follow-up is "print the k-th distinct substring in
  alphabetical order"** — CSES 2109/2110, answered by walking the same
  `sa` and `lcp` with a prefix-sum of `len − lcp`.
- Transfers to LC 1698 and to LC 1044 (Longest Duplicate Substring),
  which is this machinery stopped at `max lcp` instead of `Σ lcp`.
