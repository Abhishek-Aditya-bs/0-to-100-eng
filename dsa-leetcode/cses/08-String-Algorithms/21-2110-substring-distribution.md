# 21. Substring Distribution

> **CSES 2110** · [Task page](https://cses.fi/problemset/task/2110)
> **Difficulty** ★★★★☆ · **Pattern** LCP array + difference array
> **LeetCode cousin** LC 1698 Number of Distinct Substrings
> **Harness** FastIO required

## 1. The problem

For every length `1 … n`, report how many **distinct** substrings of
the string have exactly that length.

**Input.** One line: a string of length `n` over `a…z`.
**Output.** `n` integers — the distinct count for lengths `1, 2, …, n`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| alphabet | `a…z` |
| answers per length | `≤ min(n - L + 1, 26ᴸ)` |
| time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
abab

Output
2 2 2 1
```

Length 1 gives `a, b`; length 2 gives `ab, ba`; length 3 gives
`aba, bab`; length 4 gives only `abab`.

## 2. What is really being asked

**This is Substring Order I with the counting done per length.** The
same reduction applies: every substring is a prefix of a suffix, so
sorting the suffixes puts the distinct substrings in order, and the
LCP array says how many of each suffix's prefixes are duplicates of
the previous suffix's.

**The new part is that "fresh" is now a contiguous range of
lengths.** Suffix `sa[i]` shares its first `lcp[i]` characters with
its predecessor, so its prefixes of length `1 … lcp[i]` were already
counted. Its prefixes of length `lcp[i]+1 … n - sa[i]` are brand new,
one per length.

**So the answer is `n` range increments.** Each suffix adds `+1` to a
contiguous interval of the answer array. `n` interval updates followed
by one query of everything is the textbook cue for a **difference
array**: `+1` at the left end, `-1` just past the right end, prefix
sum at the finish. No segment tree, no BIT.

## 3. Brute force

Say the hashing solution out loud, because it is the one an
interviewer expects you to reach for. Fix a length `L`, roll a
Rabin-Karp hash across the string, drop the `n - L + 1` hashes into a
`HashSet`, report its size. Repeat for every `L`.

**Cost.** Time `O(n²)` with rolling hashes (`O(n³)` if you re-hash
each window from scratch), space `O(n)` per length.

```
n = 10⁵  ⇒  windows over all lengths = n(n+1)/2 ≈ 5·10⁹
Java does ~10⁷ ops/s with boxed HashSet<Long> in the loop
⇒  ~500 s  ⇒  TLE (limit 1.00 s), and ~50 s even with open
addressing over primitive longs
```

**And the hash itself is the second problem.** Use one 32-bit
modulus and the answer is wrong before it is slow:

```
items compared at one length  ≈ n = 10⁵
pairs                         ≈ n²/2 = 5·10⁹
expected collisions ≈ pairs / M
    M = 2³² ≈ 4.3·10⁹   ⇒  ≈ 1.2  collisions at ONE length
    M = 10⁹+7           ⇒  ≈ 5    collisions at ONE length
    M = (10⁹+7)(998244353) ≈ 10¹⁸  ⇒  ≈ 5·10⁻⁹
```

**Read it as:** a single 32-bit or single 10⁹ hash is expected to
merge distinct substrings several times *per length*, so the count
comes out too low. Only a double hash — two independent moduli,
`1 000 000 007` and `998 244 353`, with **randomly chosen bases** in
`[256, mod-2]` — pushes the effective modulus to `10¹⁸` and the
expected collision count to zero.

- fixed base mod `2⁶⁴` is worse than it looks: the Thue-Morse
  anti-hash string breaks it deterministically, and CSES lets people
  submit adversarial tests to the problem authors
- randomising the base at run time is what stops a hack aimed at one
  published constant

Even with a perfect hash the `O(n²)` walk is fatal. The suffix array
removes the quadratic and the hashing question at once.

## 4. Optimal approach

Build the suffix array and the LCP array, then read the fresh-length
range off each row.

```
  suffix (sorted)   sa   lcp   fresh lengths
  ---------------   --   ---   -------------
  ab                 2    0    1, 2
  abab               0    2    3, 4
  b                  3    0    1
  bab                1    1    2, 3

  length L :   1   2   3   4
  count    :   2   2   2   1
```

**Read it as:** row `i` is the first suffix in sorted order to own a
prefix of each length in `lcp[i] + 1 … n - sa[i]`, so it adds one to
the count of every length in that window.

- `sa[i]` — start index of the `i`-th smallest suffix
- `lcp[i]` — common prefix length with row `i-1`, and `lcp[0] = 0`
- `n - sa[i]` — the full length of suffix `sa[i]`

Now turn the `n` windows into one array with a difference array:

```
                        diff index:   1    2    3    4    5
                        -----------  ---  ---  ---  ---  ---
  ab    +1 at 1, -1 at 3               +1        -1
  abab  +1 at 3, -1 at 5                         +1        -1
  b     +1 at 1, -1 at 2               +1   -1
  bab   +1 at 2, -1 at 4                    +1        -1
                                     ---  ---  ---  ---  ---
  column sum                           +2    0    0   -1   -1
  running total  =  the answer          2    2    2    1
```

**Read it as:** a `+1` switches the contribution on at the first
fresh length and a `-1` switches it off one past the last, so the
running total at length `L` is exactly how many suffixes were the
first to own a prefix of that length.

**The steps.**

1. `sa = buildSa(s)` — prefix doubling with counting sort,
   `O(n log n)`. Each round sorts by `(rk[i], rk[i+k])`, and the
   second key needs no sorting because it is the previous round's
   order shifted left by `k`.
2. `lcp = kasai(s, sa)` — `O(n)`, using the fact that chopping one
   character off a suffix costs at most one character of agreement,
   so the running `h` falls by at most 1 per position.
3. For each `i`: `diff[lcp[i]+1]++` and `diff[n-sa[i]+1]--`.
4. Prefix-sum `diff` over `L = 1 … n` and print.

**Invariant.** After processing rows `0 … i`, the prefix sum of `diff`
at length `L` equals the number of *distinct* substrings of length `L`
that appear as a prefix of one of the suffixes `sa[0] … sa[i]`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] s = io.nextToken();
        int n = s.length;
        int[] sa = buildSa(s);
        int[] lcp = kasai(s, sa);

        // suffix sa[i] is the FIRST to own lengths
        // lcp[i]+1 .. n-sa[i]  -> one range update each
        int[] diff = new int[n + 2];
        for (int i = 0; i < n; i++) {
            diff[lcp[i] + 1]++;
            diff[n - sa[i] + 1]--;
        }
        StringBuilder sb = new StringBuilder(n * 7);
        int run = 0;
        for (int L = 1; L <= n; L++) {
            run += diff[L];
            sb.append(run).append(L < n ? ' ' : '\n');
        }
        System.out.print(sb);
        System.out.flush();
    }

    // suffix array by prefix doubling + counting sort, O(n log n)
    static int[] buildSa(byte[] s) {
        int n = s.length;
        int m = Math.max(256, n + 1);
        int[] sa = new int[n], rk = new int[n];
        int[] sk = new int[n], nr = new int[n];
        int[] c = new int[m + 1];
        for (int i = 0; i < n; i++) rk[i] = s[i] & 0xFF;
        for (int i = 0; i < n; i++) c[rk[i] + 1]++;
        for (int i = 0; i < m; i++) c[i + 1] += c[i];
        for (int i = 0; i < n; i++) sa[c[rk[i]]++] = i;
        for (int k = 1; k < n; k <<= 1) {
            int p = 0;
            for (int i = n - k; i < n; i++) sk[p++] = i;
            for (int i = 0; i < n; i++)
                if (sa[i] >= k) sk[p++] = sa[i] - k;
            Arrays.fill(c, 0);
            for (int i = 0; i < n; i++) c[rk[i] + 1]++;
            for (int i = 0; i < m; i++) c[i + 1] += c[i];
            for (int i = 0; i < n; i++) sa[c[rk[sk[i]]]++] = sk[i];
            int r = 0;
            nr[sa[0]] = 0;
            for (int i = 1; i < n; i++) {
                int a = sa[i - 1], b = sa[i];
                boolean same = rk[a] == rk[b]
                    && (a + k < n ? rk[a + k] : -1)
                     == (b + k < n ? rk[b + k] : -1);
                if (!same) r++;
                nr[b] = r;
            }
            System.arraycopy(nr, 0, rk, 0, n);
            if (r == n - 1) break;
        }
        return sa;
    }

    // Kasai: lcp[i] = LCP(suffix sa[i-1], suffix sa[i]), lcp[0]=0
    static int[] kasai(byte[] s, int[] sa) {
        int n = s.length;
        int[] rank = new int[n], lcp = new int[n];
        for (int i = 0; i < n; i++) rank[sa[i]] = i;
        int h = 0;
        for (int i = 0; i < n; i++) {
            if (rank[i] == 0) { h = 0; continue; }
            int j = sa[rank[i] - 1];
            while (i + h < n && j + h < n
                    && s[i + h] == s[j + h]) h++;
            lcp[rank[i]] = h;
            if (h > 0) h--;
        }
        return lcp;
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) { len = 0; return -1; }  // EOF sticks
            }
            return buf[ptr++];
        }

        byte[] nextToken() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            byte[] t = new byte[1 << 12];
            int k = 0;
            while (c > ' ') {
                if (k == t.length) t = Arrays.copyOf(t, k << 1);
                t[k++] = (byte) c;
                c = read();
            }
            return Arrays.copyOf(t, k);
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁵ |
|---|---|---|---|
| Re-hash every window | `O(n³)` | `O(n)` | 10¹⁵ ops, hopeless |
| Rolling hash per length | `O(n²)` | `O(n)` | ~50 s, TLE |
| SA + Kasai + difference array | `O(n log n)` | `O(n)` | 0.20 s, AC |

Measured: `a`×10⁵ → 0.18 s, random binary → 0.20 s, Fibonacci word
→ 0.16 s. The suffix array build is the whole cost; steps 3 and 4 are
two linear passes.

## 7. Gotchas

- **`diff` needs `n + 2` slots.** The right endpoint is
  `n - sa[i] + 1`, which reaches `n + 1` when `sa[i] = 0`. Size it
  `n + 1` and the longest suffix throws.
- **`lcp[0] = 0` matters here more than anywhere.** It is what makes
  the first suffix contribute lengths `1 … n - sa[0]` instead of
  silently starting at length 1 for everyone.
- **Per-length counts fit an `int`** (at most `n - L + 1 ≤ 10⁵`), but
  their **sum** is up to `n(n+1)/2 ≈ 5·10⁹`. If you extend this file
  to also print the total distinct count — that is CSES 2105 — make
  the accumulator a `long`.
- **One `StringBuilder`, one print.** `10⁵` calls to
  `System.out.println` is trap 2 in 00-Java-Toolkit.md and costs more
  than the suffix array does.
- **Do not `Arrays.sort` an `Integer[]` of suffix indices with a
  `substring` comparator.** It is `O(n² log n)`, it boxes, and it is
  the single most common way this problem TLEs.
- **The Fibonacci word is the sanity check to remember.** Its answer
  is `2 3 4 5 6 …` because a Sturmian word has exactly `L + 1`
  distinct factors of length `L`. If your output starts that way on
  `abaababaabaab…`, the LCP array is right.

## 8. Interview angle

- The probe is recognising "`n` interval updates, one final read" and
  answering "difference array" instead of reaching for a BIT. That
  single swap is the difference between `O(n log n)` extra and `O(n)`.
- The expected follow-up is the total: summing this output gives
  `Σ (n - sa[i] - lcp[i])`, the count of distinct substrings — CSES
  2105 in this folder — and it must be a `long`.
- The other follow-up is the suffix automaton, which answers the same
  question with no LCP array at all: state `v` owns exactly one
  distinct substring of each length in `len[link[v]]+1 … len[v]`, so
  the same difference array is built straight from the automaton. See
  the Substring Order II note for the construction.
- Expect to be pushed on the hashing solution's correctness before
  its speed. Being able to say "one 10⁹ modulus expects about five
  collisions per length, so I need two moduli and a random base" is
  what separates a senior answer from a textbook one.
