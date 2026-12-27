# 19. Substring Order I

> **CSES 2108** · [Task page](https://cses.fi/problemset/task/2108)
> **Difficulty** ★★★★☆ · **Pattern** Suffix array + LCP, rank-k walk
> **LeetCode cousin** none — pure CP (nearest: LC 1163 Last Substring)
> **Harness** FastIO required

## 1. The problem

Take every **distinct** substring of a string, sort them
lexicographically, print the `k`-th one.

**Input.** Line 1: a string of length `n` over `a…z`. Line 2: `k`.
**Output.** The `k`-th smallest distinct substring.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `k` | `1 ≤ k ≤ n(n+1)/2` ≈ `5·10⁹` |
| guarantee | `k` never exceeds the distinct count |
| time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
babaacbaab
10

Output
aba
```

The ten smallest distinct substrings are `a, aa, aab, aac, aacb,
aacba, aacbaa, aacbaab, ab, aba` — the tenth is `aba`.

## 2. What is really being asked

**Every substring is a prefix of a suffix.** That is the whole
reduction. The `n(n+1)/2` substrings are exactly the prefixes of the
`n` suffixes, with duplicates.

**Sort the suffixes and the substrings sort themselves.** If suffix
`A` precedes suffix `B`, then every prefix of `A` that is not also a
prefix of `B` precedes every prefix of `B` that is not a prefix of
`A`. So walking the suffix array and listing each suffix's prefixes
shortest-first enumerates the distinct substrings in sorted order —
as long as you skip the ones already emitted.

**How many were already emitted?** Exactly the prefixes shared with
the previous suffix in sorted order, and that count is their longest
common prefix. So suffix `sa[i]` contributes `n - sa[i] - lcp[i]`
fresh substrings and finding the `k`-th is a running subtraction over
`n` buckets. Note `k` reaches `5·10⁹`: every counter is a `long`.

## 3. Brute force

Say it out loud first: dump every substring into a `TreeSet<String>`
and index into it.

**Cost.** Time `O(n² log n)` comparisons on `O(n)`-length strings,
space `O(n³)` bytes once the strings are materialised.

```
n = 10⁵  ⇒  substrings = n(n+1)/2 ≈ 5·10⁹ String objects
characters if materialised ≈ n³/6 ≈ 1.7·10¹⁴ bytes
Java does ~10⁷ ops/s with Strings in a TreeSet
⇒  ~500 000 s  ⇒  TLE and MLE by five orders of magnitude
```

`n = 3000` already blows 512 MB. The quadratic set of substrings must
stay implicit; only the `n` suffixes may ever be named.

## 4. Optimal approach

Build the suffix array, build the LCP array, walk once.

```
 i  sa lcp  suffix (sorted)  new distinct prefixes     count
 -- -- ---  ---------------  -----------------------   -----
 0   7   0  aab              a, aa, aab                  3
 1   3   2  aacbaab          aac ... aacbaab             5
 2   8   1  ab               ab                          1
 3   1   2  abaacbaab        aba ... abaacbaab           7  <-k=10
 4   4   1  acbaab           ac ... acbaab               5
 5   9   0  b                b                           1
 6   6   1  baab             ba, baa, baab               3
 7   2   3  baacbaab         baac ... baacbaab           5
 8   0   2  babaacbaab       bab ... babaacbaab          8
 9   5   0  cbaab            c ... cbaab                 5
```

**Read it as:** row `i` owns the prefixes of suffix `sa[i]` of length
`lcp[i] + 1` up to `n - sa[i]`; shorter ones belong to row `i-1`.

- `sa[i]` — start index of the `i`-th smallest suffix
- `lcp[i]` — common prefix length of rows `i-1` and `i`
- `count = n - sa[i] - lcp[i]` — fresh substrings this row adds

Running totals `3, 8, 9, …`: `k = 10` lands in row 3 with one unit to
spare, so the answer is the prefix of suffix `1` of length
`lcp[3] + 1 = 3`, namely `aba`.

**The suffix array — prefix doubling with radix sort.** Round `k`
ranks every suffix by its first `k` characters, and the next round
ranks by the pair `(rk[i], rk[i+k])`, doubling the resolved length.
After `⌈log₂ n⌉` rounds all ranks are distinct.

```
   previous sa  (sorted by k characters)
        |
        |  drop entries < k, subtract k from the rest,
        |  prepend the k tails that have no second half
        v
   sk[]  = every suffix in SECOND-key order, for free
        |
        |  one STABLE counting sort on rk[] (first key)
        v
   new sa = sorted by 2k characters
```

**Read it as:** the second key needs no sorting at all — it is the
previous round's answer shifted left by `k`. One stable counting sort
per round on the first key finishes the job, so a round is `O(n)`,
not `O(n log n)`.

**The LCP array — Kasai.** Process positions in *string* order and
keep `h` alive across iterations:

```
if LCP(suffix i, its predecessor) = h,
then LCP(suffix i+1, its predecessor) ≥ h - 1
```

**Read it as:** chopping the first character off both suffixes costs
at most one character of agreement, so `h` drops by at most 1 per
step. It therefore rises at most `2n` times in total and the inner
`while` is `O(n)` overall — Kasai is linear.

**The steps.**

1. `sa = buildSa(s)` — prefix doubling, `O(n log n)`.
2. `lcp = kasai(s, sa)` — `O(n)`.
3. Walk `i = 0 … n-1`. If `k ≤ n - sa[i] - lcp[i]` the answer starts
   at `sa[i]` with length `lcp[i] + k`; else subtract and continue.

**Invariant.** Before row `i`, `k` is the rank *among the substrings
not yet emitted*, and everything emitted is smaller than everything
remaining.

## 5. Java solution

```java
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] s = io.nextToken();
        long k = io.nextLong();
        int n = s.length;
        int[] sa = buildSa(s);
        int[] lcp = kasai(s, sa);

        int start = 0, len = 0;
        for (int i = 0; i < n; i++) {
            // suffix sa[i] adds these NEW distinct substrings
            long fresh = n - sa[i] - lcp[i];
            if (k <= fresh) {
                start = sa[i];
                len = lcp[i] + (int) k;
                break;
            }
            k -= fresh;
        }
        OutputStream os = new BufferedOutputStream(
                System.out, 1 << 16);
        os.write(s, start, len);
        os.write('\n');
        os.flush();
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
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
| `TreeSet` of all substrings | `O(n² log n)` | `O(n³)` B | MLE at n = 3000 |
| Suffix sort by comparator | `O(n² log n)` | `O(n)` | TLE |
| SA doubling + Kasai + walk | `O(n log n)` | `O(n)` | 0.17 s, AC |

Measured: `a`×10⁵ → 0.13 s, random binary → 0.14 s, Fibonacci word
→ 0.12 s. The doubling build dominates; the walk is one linear scan.

## 7. Gotchas

- **`k` is a `long`.** `n(n+1)/2 = 5·10⁹` overflows `int` by 2.3×.
  Read with `nextLong`, subtract in `long`, and cast to `int` only
  *after* `k ≤ fresh` has bounded it by `n`.
- **Declare `fresh` as `long` too.** The value fits an `int`, but the
  comparison `k <= fresh` must widen `fresh`, never truncate `k`.
- **`lcp[0] = 0`, always.** The first suffix has no predecessor, so
  all its prefixes are fresh. Kasai's `rank[i] == 0` branch is what
  stops you indexing `sa[-1]`.
- **Never sort suffixes with a `Comparator<Integer>` and
  `substring`.** It reads cleanly and is `O(n² log n)` with boxing on
  top — traps 4 and 6 of 00-Java-Toolkit.md at once.
- **The answer can be the whole string.** For `a`×10⁵ with `k = n`
  it is 10⁵ characters. Emit it as a byte range of the input array,
  never as a built-up concatenation.

## 8. Interview angle

- The probe is the reduction, not the code: "every substring is a
  prefix of a suffix" plus "LCP counts what was already emitted".
  Say those two sentences and you usually get the suffix array handed
  to you as a black box.
- The immediate follow-up is **Substring Order II** (CSES 2109, the
  next file here): the same question counting duplicates, where the
  suffix array stops being enough and a suffix automaton takes over.
  Then "count distinct substrings per length" — CSES 2110.
- Expect "why is Kasai linear?". The `h - 1` lemma is the answer, and
  it is the same amortised-potential argument that justifies the
  two-pointer solutions to LC 3 and LC 76.
