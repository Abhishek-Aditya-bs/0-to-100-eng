# 06. Longest Palindrome

> **CSES 1111** · [Task page](https://cses.fi/problemset/task/1111)
> **Difficulty** ★★★★☆ · **Pattern** Manacher palindrome radii
> **LeetCode cousin** Longest Palindromic Substring (LC 5), 500× bigger
> **Harness** FastIO required

---

## 1. The problem

Find the longest substring of the given string that reads the same
forwards and backwards, and print it. If several substrings tie for the
longest, any one of them is accepted.

**Input.** One line: the string, length `n`, characters `a … z`.

**Output.** One line: a longest palindromic substring.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, string length | `1 ≤ n ≤ 10⁶` |
| Alphabet | `a … z` only |
| Answer length | between 1 and `n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
aybabtu

Output
bab
```

`bab` is a palindrome of length 3. Nothing longer works: `aba` never
appears contiguously, and every length-4 window here has mismatched
ends.

---

## 2. What is really being asked

**Every palindrome has a centre, so stop enumerating substrings and
enumerate centres.** There are `n` character-centres for odd lengths
and `n − 1` gap-centres for even lengths — `2n − 1` in all, versus
`n²/2` substrings. Each centre has one number attached to it: how far
the palindrome around it reaches.

**The odd/even split is an annoyance, not a difficulty.** Interleave a
separator character between every pair of letters, plus one at each
end. Every palindrome of the original — odd or even — becomes an
odd-length palindrome in the transformed string, centred on a real
letter or on a separator respectively. One loop now covers both.

**The real content is reuse.** Expanding every centre from scratch is
`O(n²)`. But if you already know a palindrome that stretches far to the
right, then everything inside it is mirrored, and the answer for a
centre inside it is *already known* from its mirror image — free, until
the mirror bumps into the boundary. That is Manacher's algorithm, and
it is the same "rightmost known box" trick that makes the Z-function
linear (file `02`, §8).

---

## 3. Brute force

**What you say out loud first:** "For each of the `2n − 1` centres,
expand outwards while the two characters match, and remember the best."
This is the accepted answer to LC 5 and it is genuinely the right first
answer — it is short, obviously correct, and needs no transformation.

**Cost.** Time `O(n²)`, space `O(1)`.

```
centres      = 2n − 1 ≈ 2 × 10⁶
expansion    = up to n/2 per centre on aaa…a
total        ≈ n²/2 = 5 × 10¹¹ comparisons
Java ≈ 10⁸ ops/s  ⇒  ~5000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** on a string of a million identical characters every
centre expands halfway across the string, so the expansions add up to
half a trillion comparisons.

- the DP variant — `dp[i][j]` = "is `s[i…j]` a palindrome?" — is worse:
  `10¹²` booleans is a terabyte, an MLE before it is a TLE
- binary search on the radius with a rolling hash gets `O(n log n)`,
  correct if double-hashed, but does strictly more work than Manacher
  and risks collisions for nothing

---

## 4. Optimal approach

**Step one, the transform.** Wrap the string in sentinels and separate
every character:

```
   s = aybabtu

   t   ^  #  a  #  y  #  b  #  a  #  b  #  t  #  u  #  @
   i   0  1  2  3  4  5  6  7  8  9 10 11 12 13 14 15 16
   p   -  0  1  0  1  0  1  0  3  0  1  0  1  0  1  0  -
```

**Read it as:** `p[i]` is the radius of the longest palindrome centred
at `t[i]`, measured in transformed positions — and because exactly one
`#` sits between any two letters, **that number is the length of the
corresponding palindrome in the original string.**

- `^` and `@` are sentinels that match nothing, so the expansion loop
  needs no bounds check — it stops on them automatically (any two
  distinct non-alphabet bytes will do)
- the winner above is `p[8] = 3`, centred on the `a` of `bab`
- the original start index is `(i − p[i]) / 2`, here `(8 − 3)/2 = 2`

**Step two, the reuse.** Keep the palindrome whose right edge `r`
reaches furthest right so far, and its centre `c`.

```
   the rightmost known palindrome: centre c, right edge r

       l                 c                 r
       ├─────────────────┼─────────────────┤
             ▲                       ▲
            mir                      i          mir = 2c − i

   t[l … r] is a palindrome ⇒ the left half mirrors the right half
   ⇒ p[i] starts at min(p[mir], r − i) with zero comparisons
```

**Read it as:** `i` and its mirror `mir` sit at equal distances from
`c`, so whatever palindrome surrounds `mir` is reflected around `i` —
but only as far as `r`, because beyond `r` nothing has been verified.

- `min(p[mir], r − i)` — take the mirror's answer, clipped at the
  boundary of what is actually known
- if `p[mir] < r − i` the mirrored palindrome fits strictly inside, so
  `p[i] = p[mir]` exactly and no expansion is possible
- if `p[mir] ≥ r − i` the answer is at least `r − i` and may be larger,
  so you must expand by brute force from there

**The steps.**

1. Build `t` of length `2n + 3`: `^`, then `#` and `s[i]` alternating,
   then a final `#` and `@`.
2. `c = r = 0`. For `i = 1 … 2n+1`: seed
   `k = (i < r) ? min(r − i, p[2c − i]) : 0`.
3. Expand: `while (t[i+k+1] == t[i−k−1]) k++`. Store `p[i] = k`.
4. If `i + k > r`, set `c = i` and `r = i + k`.
5. Track the largest `k` and its centre `bi`. The answer is the
   substring of `s` at `(bi − k) / 2`, of length `k`.

**Invariant.** When the loop reaches `i`, `[c − p[c], c + p[c]]` is the
verified palindrome with the largest right edge among all centres
`< i`, and `p[j]` is final and exact for every `j < i`.

**Why it is linear.** Every comparison in the `while` that *succeeds*
pushes `r` one step further right, and `r` never moves left. So the
successful comparisons total at most `2n + 3` across the entire run.
Each centre contributes at most one failed comparison. Total `O(n)`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        byte[] s = io.nextBytes();
        int n = s.length;

        int m = 2 * n + 3;                // ^ #a#b#...#  @
        byte[] t = new byte[m];
        t[0] = '^';
        t[m - 2] = '#';
        t[m - 1] = '@';                   // sentinels never match
        for (int i = 0; i < n; i++) {
            t[2 * i + 1] = '#';
            t[2 * i + 2] = s[i];
        }

        int[] p = new int[m];
        int c = 0, r = 0, best = 0, bi = 0;
        for (int i = 1; i < m - 1; i++) {
            // seed from the mirror, clipped at the known edge r
            int k = i < r ? Math.min(r - i, p[2 * c - i]) : 0;
            while (t[i + k + 1] == t[i - k - 1]) k++;
            p[i] = k;
            if (i + k > r) { c = i; r = i + k; }
            if (k > best) { best = k; bi = i; }
        }

        int st = (bi - best) / 2;         // back to s coordinates
        byte[] out = new byte[best + 1];
        System.arraycopy(s, st, out, 0, best);
        out[best] = '\n';
        System.out.write(out, 0, best + 1);
        System.out.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        // token straight into bytes - no String at n = 10^6
        byte[] nextBytes() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            byte[] a = new byte[1 << 4];
            int sz = 0;
            while (c > ' ') {
                if (sz == a.length) a = Arrays.copyOf(a, sz << 1);
                a[sz++] = (byte) c;
                c = read();
            }
            return Arrays.copyOf(a, sz);
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| `dp[i][j]` palindrome table | `O(n²)` | `O(n²)` | 10¹² cells — MLE |
| Expand around every centre | `O(n²)` | `O(1)` | ~5000 s — TLE |
| Hash + binary search radius | `O(n log n)` | `O(n)` | ~1.5 s — risky |
| Manacher | `O(n)` | `O(n)` | ~0.15 s — AC |

Manacher's space is one `byte[2n+3]` and one `int[2n+3]` — about 2 MB
plus 8 MB at `n = 10⁶`, nowhere near the 512 MB ceiling.

---

## 7. Gotchas

- **The sentinels are load-bearing.** `^` at index 0 and `@` at the
  end must differ from each other and from every other character. They
  are what lets the inner `while` run with no bounds test, which is
  most of the constant-factor win. Drop them and you get an
  `ArrayIndexOutOfBoundsException`, i.e. a runtime error on CSES.
- **`p[i]` is already the original length — do not halve it.** The
  identity holds only because the separators alternate perfectly; it is
  the single most useful fact about the transform and the easiest to
  second-guess at 2 a.m.
- **The start index is `(bi − best) / 2`,** integer division included.
  For an even-length answer `bi − best` is odd and the truncation is
  exactly right; deriving it as `(bi − best + 1) / 2` is off by one.
- **Update `r` only when `i + k > r`.** Writing `c = i; r = i + k;`
  unconditionally throws away the rightmost box and silently degrades
  the algorithm to `O(n²)` — it still gives the right answer, so the
  bug shows up as a TLE, not a WA.
- **Do not build `t` as a `String` with `+=`** — that is `O(n²)`
  copying, and it dwarfs the algorithm it feeds. And check `n = 1`:
  `m = 5`, best `k = 1` at `i = 2`, `st = (2 − 1) / 2 = 0`.

---

## 8. Interview angle

- **The probe is "why is Manacher linear?"** Answer with the monotone
  edge: every successful character comparison advances `r`, `r` only
  moves right, and it stops at `2n + 3` — so successes are bounded
  globally, not per centre. Same argument as the Z-function's box.
- **The follow-up is usually counting, not finding.** "How many
  palindromic substrings are there?" — sum `⌈p[i]/2⌉` over character
  centres and `⌊p[i]/2⌋` over separator centres, or reason directly on
  the odd/even radii. The radii array answers far more than the maximum.
- **The other follow-up is "what if I need every distinct palindrome?"**
  That is Eertree (palindromic tree), which stores the `≤ n` distinct
  palindromic substrings in `O(n)` nodes with suffix links — the same
  link structure as KMP and Aho-Corasick, one more time.
- **Transfers to:** Longest Palindromic Substring (LC 5), Palindromic
  Substrings (LC 647), Shortest Palindrome (LC 214 — Manacher at index
  0, or the KMP trick from file `02`).
