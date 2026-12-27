# 18. Bracket Sequences II

> **CSES 2187** · [Task page](https://cses.fi/problemset/task/2187)
> **Difficulty** ★★★★☆ · **Pattern** Reflection principle, offset start
> **LeetCode cousin** none — pure CP (nearest: LC 22 Generate Parens)
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

Same object as the previous file — balanced bracket sequences of length
`n` — but now the first `k` characters are already fixed. Count the
completions that make the whole string balanced, mod `10⁹ + 7`.

**Input.** Line 1: integer `n`. Line 2: a string of `k` characters,
each `(` or `)`, the fixed prefix.

**Output.** One integer — the number of valid completions, mod
`10⁹ + 7`.

| Quantity | Range |
|---|---|
| `k`, `n` | `1 ≤ k ≤ n ≤ 10⁶` |
| prefix chars | `(` and `)` only |
| modulus | `10⁹ + 7` (prime) |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
6
(()

Output:
2
```

The prefix `(()` leaves one bracket open. The only ways to finish in
three characters are `(())()` and `(()())`.

## 2. What is really being asked

**The prefix is not data, it is a starting height.** Everything the
first `k` characters did is summarised by one number: how many brackets
are still open. Call it `h`. If the prefix itself ever went negative,
the answer is 0 and nothing else matters.

**So the real question is a shifted ballot problem.** Count walks of
`r = n − k` steps that start at height `h`, end at height 0, and never
dip below 0. File 17 was the special case `h = 0`, which collapses to a
Catalan number; here `h` is arbitrary, so the closed form does not
collapse and you keep the subtraction of two binomials.

**Reflection does not care about the start.** It mirrors the head of a
bad walk across `h = −1`; the only thing `h` changes is where the
mirrored walk begins.

## 3. Brute force

Try every completion: `2^r` strings, each validated with a counter.
Or, slightly smarter, the `O(n²)` DP `dp[i][h]` — ways to be at height
`h` after `i` more characters — seeded at `dp[0][h] = 1`.

**Cost.** Time `O(2^r · r)` for enumeration, `O(n²)` for the DP.

```
r = 10⁶  ⇒  DP table is 10⁶ × 10⁶ = 10¹² cells
Java does ~10⁸ simple ops/s  ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
even a rolling 1-D row is 10¹² updates
```

The DP is the right *idea* — it is the walk count — but it recomputes
cell by cell what two binomials give in `O(1)`.

## 4. Optimal approach

**Step 1 — reduce the prefix to `h`.** Scan it once, `+1` for `(`,
`−1` for `)`, bail out with 0 the instant the running height is
negative:

```
prefix   (   (   )
height   1   2   1     ->  h = 1,  never negative  ✓
                           r = n − k = 6 − 3 = 3
```

**Step 2 — describe the tail.** We need `r` more steps, from height `h`
down to 0. With `u` ups and `d` downs:

```
u + d = r          (all remaining slots used)
h + u − d = 0      (must land on the floor)
  ⇒  u = (r − h)/2 ,  d = (r + h)/2
```

**Read it as:** the tail has one legal shape count only if `r − h` is
even and non-negative; otherwise there is literally no completion.

- `r` — free positions after the prefix, `n − k`
- `h` — brackets still open after the prefix
- `u`, `d` — up-steps (`(`) and down-steps (`)`) in the tail

**Step 3 — count with the floor ignored.** Choose which `u` of the `r`
slots are `(`: that is `C(r, u)`.

**Step 4 — reflect away the bad ones.** A bad tail touches `h = −1`.
Flip everything before the first touch:

```
┌────────────────────────────────────────────────────┐
│  bad tail :   h  ─ ─ ─ ─▶ −1  ───────────▶  0      │
│                  (flip head across −1)             │
│  image    : −2−h ─ ─ ─ ─▶ −1  ───────────▶  0      │
└────────────────────────────────────────────────────┘
```

An image walk rises by `h + 2` over `r` steps, so it has
`u' = (r − h)/2 − 1 = u − 1` up-steps. Count: `C(r, u − 1)`.

**Step 5 — the formula.**

```
answer = C(r, u) − C(r, u − 1),   u = (r − h)/2
answer = 0                        if h > r or (r−h) odd
                                  or the prefix dipped
```

**Worked example, the sample.** `n = 6`, prefix `(()`, so `h = 1`,
`r = 3`, `u = 1`. The three tails with one `(` are `())`, `)()`,
`))(`; the third falls through the floor. `C(3,1) − C(3,0) = 3 − 1 = 2`
counts exactly the first two, i.e. `(()())` and `(())()`.

**Step 6 — binomials mod p in `O(1)` each.** Build `fact[0..n]`
forward, get `invFact[n]` with one Fermat `power` (00-Java-Toolkit.md
§6), then walk `invFact` *backward* using
`invFact[i-1] = invFact[i] · i`. That is one modpow for the whole
table instead of `n` of them.

**Invariant.** `fact[i] · invFact[i] ≡ 1 (mod 10⁹+7)` for every `i`,
so `C(a,b)` is a pure product and never needs a division.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static long[] fact, invFact;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        String p = io.next();
        int k = p.length();
        int h = 0;
        for (int i = 0; i < k; i++) {
            h += p.charAt(i) == '(' ? 1 : -1;
            if (h < 0) { done(io, 0); return; }  // prefix illegal
        }
        int r = n - k;                    // free slots left
        if (h > r || (((r - h) & 1) == 1)) { done(io, 0); return; }
        build(n);
        int u = (r - h) / 2;              // '(' still to place
        done(io, (comb(r, u) - comb(r, u - 1) + MOD) % MOD);
    }

    static void done(FastIO io, long v) {
        io.println(v);
        io.flush();
    }

    static void build(int n) {
        fact = new long[n + 1];
        invFact = new long[n + 1];
        fact[0] = 1;
        for (int i = 1; i <= n; i++) {
            fact[i] = fact[i - 1] * i % MOD;
        }
        invFact[n] = power(fact[n], MOD - 2, MOD);
        for (int i = n; i > 0; i--) {     // one modpow for all
            invFact[i - 1] = invFact[i] * i % MOD;
        }
    }

    static long comb(int a, int b) {
        if (b < 0 || b > a) return 0;
        return fact[a] * invFact[b] % MOD * invFact[a - b] % MOD;
    }

    static long power(long b, long e, long m) {
        long r = 1; b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
            e >>= 1;
        }
        return r;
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate tails | `O(2^r · r)` | `O(n)` | hopeless past `r ≈ 40` |
| Height DP | `O(n²)` | `O(n)` | `10¹²` updates — TLE |
| Reflection | `O(n + log MOD)` | `O(n)` | ~3·10⁶ ops — AC |

## 7. Gotchas

- **Validate the prefix first.** `(()))(` has final height 0 and would
  sail through a formula that only looks at `h`. The instant the
  running height is negative the answer is 0.
- **Three separate zero cases.** prefix dipped; `h > r` (not enough
  slots to close everything); `r − h` odd (parity). Miss any one and
  you print a garbage binomial or index out of range.
- **`comb` must clamp, not crash.** When `u = 0`, `comb(r, −1)` is
  asked for; the `b < 0 || b > a` guard returning 0 is what makes the
  single formula cover every case.
- **Subtract with `+ MOD`.** `C(r,u)` can be numerically smaller than
  `C(r,u−1)` after reduction, and Java's `%` keeps the dividend's sign.
- **Read `k` from the string, never from a second integer.** There is
  no `k` on the input; the prefix's own length is `k`.

## 8. Interview angle

- The probe is **"generalise your Catalan answer"**. Interviewers love
  this because the naive reaction is to re-derive a DP; the strong
  answer is "the prefix is just a starting height, and reflection
  already handles an arbitrary start".
- Expect **"what if the fixed characters were scattered, not a
  prefix?"** — that breaks the closed form and genuinely needs a DP or
  an inclusion-exclusion over the gaps. Say so; it shows you know the
  boundary of the trick.
- Expect **"give me one completion, not the count"** — greedy: `u`
  pairs first, then close the `h` open brackets. Transfers to any
  "count lattice paths on one side of a line" question.
