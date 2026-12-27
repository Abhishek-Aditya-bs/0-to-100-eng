# 07. All Palindromes

> **CSES 3138** · [Task page](https://cses.fi/problemset/task/3138)
> **Difficulty** ★★★★☆ · **Pattern** Manacher radii swept by end index
> **LeetCode cousin** Longest Palindromic Substring (LC 5) — the same
> radii, except LC wants one maximum and CSES wants all `n` answers
> **Harness** FastIO required

---

## 1. The problem

You are given one lowercase string. For **every** position `i` you must
report the length of the longest palindromic substring that **ends** at
`i`. Not the longest overall, not the one centred at `i` — the longest
one whose last character sits at index `i`.

**Input.** A single line: a string of length `n` over `a…z`.

**Output.** `n` space-separated integers, the answer for each position
in order.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| alphabet | lowercase `a…z` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
ababbababaa

Output
1 1 3 3 2 4 6 8 5 5 2
```

Position 8 answers `8` because `s[1…8] = ababbaba` reads the same both
ways. Position 2 answers `1`: `ab` is not a palindrome, so the best is
the single letter. Every position answers at least `1`.

---

## 2. What is really being asked

**This is "compute all palindromic radii, then re-index them".** A
palindrome is described naturally by its *centre*; the question is
phrased by its *end*. Two coordinate systems over the same set of
objects, and the whole task is the change of coordinates. Manacher's
algorithm is the only thing that gives the radii in linear time —
expand-around-centre gives the same radii in `O(n²)`, which at
`n = 2·10⁵` is 4·10¹⁰ comparisons.

**The second half is the twist people miss.** A centre `c` with radius
`r` is not one palindrome, it is `r` nested ones sharing that centre,
ending at every position from `c` to `c + r`. One centre therefore
paints a whole *interval* of end positions. For a fixed end `e` the
longest palindrome comes from the **leftmost** centre still reaching
`e` — and "leftmost centre that reaches me" is a monotone sweep, not a
search.

---

## 3. Brute force

Out loud in an interview: "For each end `i`, walk the start pointer from
`0` upward and stop at the first start that makes `s[start…i]` a
palindrome." Checking one substring is `O(n)`, so that is `O(n³)`. The
standard fix is the palindrome DP table,
`pal[a][b] = (s[a] == s[b]) && pal[a+1][b-1]`, at `O(n²)`.

**Cost.** Time `O(n²)`, space `O(n²)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ table cells
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
memory: 4·10¹⁰ bytes = 40 GB  ⇒  MLE (limit 512 MB)
```

**Read it as:** the quadratic version fails on *both* axes at once, so
no constant-factor rescue exists. Expand-around-centre fixes the memory
(`O(n)`) and still needs 400 seconds.

---

## 4. Optimal approach

### 4.1 Kill the odd/even split with a separator

Palindromes come in two flavours (`aba`, `abba`) and handling them
separately doubles the code and the bugs. Interleave a character that
never appears in the input:

```
s     =   a   b   b   a
t     = # a # b # b # a #
index   0 1 2 3 4 5 6 7 8
p[i]    0 1 0 1 4 1 0 1 0
```

Now **every** palindrome of `s` is an odd-length palindrome of `t`
centred on one index, and `p[i]` — the radius in `t` — is exactly the
palindrome's length in `s`. Letters sit at odd indices and `#` at even
ones, so `p[i]` gets the right parity for free.

### 4.2 Manacher: never re-compare a character you already know

Keep the palindrome discovered so far whose right edge reaches furthest.
Call its centre `c` and its right edge `r = c + p[c]`. For a new index
`i ≤ r`, its mirror inside that palindrome is `i' = 2c − i`:

```
      c−p[c]              c               i           r = c+p[c]
        ├──────────────────┼──────────────┼────────────┤
        │        ╔═══╗     │              │            │
        │        ║ i'║ ◄───┼── mirror ────┤ i          │
        │        ╚═══╝     │              │            │
        └───────── known palindrome ──────────────────-┘

  start p[i] at  min( p[i'], r − i )   then expand naively
```

**Read it as:** whatever palindrome sits at the mirror is copied to `i`
for free, but never past the right edge `r`, because outside `r` nothing
has been verified yet.

- `p[i']` — the already-computed radius at the mirror index
- `r − i` — how much of the known palindrome is still ahead of `i`
- the `min` is load-bearing. Drop it and you both report palindromes
  that were never checked *and* lose the linear bound.

Each naive expansion step past that starting point pushes `r` one step
right, and `r` never moves left — so all expansion work sums to `O(n)`.

### 4.3 Re-index from centres to ends

Index `i` of `t` with radius `p[i]` represents the nested family

```
  radius  p[i], p[i]−2, p[i]−4, …, down to 1 or 0
  end (1-based in s)  e = (i + radius) / 2
  length at that end  L = radius = 2e − i
```

**Read it as:** shrinking the radius by 2 in `t` peels one character off
each side, walking the end position down by exactly 1 in `s`.

- `e` — the 1-based end position in the original string
- `L = 2e − i` — length falls as the centre index `i` grows, so for a
  fixed `e` the **smallest** `i` reaching `e` wins

So centre `i` covers the end interval `[⌈i/2⌉, (i + p[i])/2]`, and both
endpoints are non-decreasing in `i`. Sweep `i` upward, keep `cur` = the
furthest end already answered, paint only `(cur, (i+p[i])/2]`.

**Invariant.** After centre `i`, every end `≤ cur` holds the true
maximum — any centre that could beat it has index `< i` and is already
processed.

Traced on `abba`, with `E = (i + p[i])/2`:

```
i=1 (a): E=1, paint e=1 → 2·1−1 = 1     cur=1
i=3 (b): E=2, paint e=2 → 2·2−3 = 1     cur=2
i=4 (#): E=4, paint e=3 → 2·3−4 = 2     cur=4
                paint e=4 → 2·4−4 = 4
i=5..8 : E ≤ 4, nothing left to paint   → 1 1 2 4
```

Ends 3 and 4 are both painted by centre `i = 4`, the `#` between the two
`b`s: `bb`, then `abba`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        String s = io.next();
        int n = s.length();
        int m = 2 * n + 1;

        // t = # s0 # s1 # ... # : all palindromes become odd
        char[] t = new char[m];
        for (int i = 0; i < m; i++)
            t[i] = (i & 1) == 0 ? '#' : s.charAt(i >> 1);

        // ---- Manacher: p[i] = radius in t = length in s ----
        int[] p = new int[m];
        int c = 0, r = -1;              // r = c + p[c], right edge
        for (int i = 0; i < m; i++) {
            int k = i > r ? 0 : Math.min(p[2 * c - i], r - i);
            while (i - k - 1 >= 0 && i + k + 1 < m
                    && t[i - k - 1] == t[i + k + 1]) k++;
            p[i] = k;
            if (i + k > r) { c = i; r = i + k; }
        }

        // ---- sweep centres left to right, paint end slots ----
        int[] ans = new int[n + 1];     // 1-based end positions
        int cur = 0;                    // furthest end already fixed
        for (int i = 0; i < m; i++) {
            int end = (i + p[i]) >> 1;
            int from = Math.max((i + 1) >> 1, cur + 1);
            for (int e = from; e <= end; e++) ans[e] = 2 * e - i;
            if (end > cur) cur = end;
        }

        for (int e = 1; e <= n; e++) {
            io.print(ans[e]);
            io.print(e == n ? '\n' : ' ');
        }
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Palindrome DP table | `O(n²)` | `O(n²)` | TLE **and** MLE |
| Expand around centre | `O(n²)` | `O(n)` | ~400 s, TLE |
| Manacher + end sweep | `O(n)` | `O(n)` | ~0.1 s, AC |

One `char[]` and one `int[]` of size `2n+1`, one `int[]` of size `n+1`:
about 3.6 MB at the limit.

---

## 7. Gotchas

- **The `min(p[2c−i], r−i)` clamp is not an optimisation, it is the
  algorithm.** Without it you claim palindromes past the verified right
  edge, and the expansion loop stops being amortised `O(n)`.
- **Guard the mirror index.** `2c − i` is only meaningful when `i ≤ r`;
  the `i > r ? 0 : …` branch is what keeps it in range.
- **The paint loop reads quadratic and is not.** `cur` only increases,
  so the inner loop runs `n` times across the whole sweep. Do not "fix"
  it into a binary search — that adds a `log` for nothing.
- **Every answer is at least 1.** A zero means the sweep skipped a
  position; the usual cause is `i/2` instead of `⌈i/2⌉ = (i+1)>>1`.
- **One line, one flush.** A `System.out.println` per value is trap 2
  from 00-Java-Toolkit.md and costs seconds, not milliseconds.

---

## 8. Interview angle

- **What gets probed.** Most interviewers open with LC 5, Longest
  Palindromic Substring, and accept expand-around-centre at `O(n²)`.
  Saying "Manacher gets this to `O(n)`" and then writing the eight-line
  core separates "knows the pattern" from "knows the algorithm".
- **The follow-up.** "Now answer for every ending index, not just the
  global best." That is this problem: the radii are already computed,
  you are only changing coordinates.
- **The alternative they may push.** An *eertree* (palindromic tree)
  answers it directly — after feeding character `i` the current node is
  the longest palindromic suffix, so `ans[i]` is free. It costs
  `O(n·26)` transition memory against Manacher's `O(n)`. Worth naming,
  not worth writing under time pressure.
- **Transfers to.** LC 5; LC 647 (Palindromic Substrings, which is
  `Σ ⌈p[i]/2⌉` over this same array); LC 214 (Shortest Palindrome) —
  that one is *not* Manacher, it is KMP on `s + '#' + reverse(s)`.
