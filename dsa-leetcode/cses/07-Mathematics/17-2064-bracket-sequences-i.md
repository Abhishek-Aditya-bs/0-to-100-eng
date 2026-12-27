# 17. Bracket Sequences I

> **CSES 2064** · [Task page](https://cses.fi/problemset/task/2064)
> **Difficulty** ★★★☆☆ · **Pattern** Catalan number mod prime
> **LeetCode cousin** Unique Binary Search Trees (LC 96)
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

Count the bracket sequences of length `n` that are *balanced*: every
prefix has at least as many `(` as `)`, and the whole string has equal
counts. Print the count modulo `10⁹ + 7`.

**Input.** One line with one integer `n`.

**Output.** One integer — the number of valid sequences, mod `10⁹ + 7`.

| Quantity | Range |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| modulus | `10⁹ + 7` (prime) |
| time limit | 1.00 s |
| memory limit | 512 MB |

**Example**

```
Input:
6

Output:
5
```

The five sequences of length 6 are `()()()`, `()(())`, `(())()`,
`((()))`, `(()())` — every other arrangement of three `(` and three
`)` closes a bracket that was never opened.

## 2. What is really being asked

**This is the Catalan number in a costume.** Balanced brackets, binary
trees with `k` internal nodes, triangulations of a convex polygon,
monotone lattice paths under the diagonal — all the same count. If you
recognise the object you are done in one line; the work is computing
`C(2k, k)/(k+1)` mod a prime without ever dividing.

**Turn the string into a walk.** Read left to right, `(` is `+1` and
`)` is `-1`. A sequence of length `n` becomes a path of `n` unit steps.
Balanced means: the path ends at height 0, and it never goes below 0.

**So the question is a counting-with-a-floor question.** Counting paths
that end at 0 is trivial — choose which `k` of the `2k` steps go up.
The floor is the only hard part, and the reflection principle removes
it with a bijection rather than a DP.

**Odd `n` is free.** A path of odd length cannot end at height 0, so
the answer is 0 with no arithmetic at all. Guard that first.

## 3. Brute force

Generate every string of `n` characters over `{'(' , ')'}` and test
each one with a running counter: reject the moment the counter goes
negative, accept if it ends at zero.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 40   ⇒  2⁴⁰ ≈ 1.1 × 10¹²
Java does ~10⁸ simple ops/s  ⇒  ~3 hours  ⇒  TLE
n = 10⁶  ⇒  not a number anyone writes down
```

The usual next step — an `O(n²)` DP over `dp[i][h]` = ways to reach
height `h` after `i` steps — is correct and dies more slowly:
`(10⁶)² = 10¹²` cell updates. Still dead. Only a closed form survives.

## 4. Optimal approach

**The walk picture.** Height after each character, for `()(())`:

```
  h
  2 |                 ┌───┐
  1 |   ┌───┐   ┌─────┘   └───┐
  0 ●───┘   └───┘             └───●
      (   )   (   (   )   )
      1   2   3   4   5   6
```

It never dips below the 0 line, so it is valid. Contrast `())(()`:

```
  h
  1 |   ┌───┐               ┌───┐
  0 ●───┘   └───┐   ┌───────┘   └
 -1 |           └───┘   ← first dip, at step 3
      (   )   )   (   (   )
```

**Step 1 — count paths with no floor.** A path of `2k` steps ending at
height 0 uses exactly `k` up-steps. Choosing which positions are up
gives `C(2k, k)` paths, floor ignored.

**Step 2 — reflect the bad ones.** Take any bad path. Let `t` be the
first step at which it touches height `-1`. Flip every step *before*
`t` (up ↔ down). The tail is untouched, so the path still ends at 0,
but the start moved from height 0 to height `-2`:

```
┌──────────────────────────────────────────────────────┐
│  bad path :  0  ─ ─ ─ ─▶ -1  ────────────▶ 0         │
│                 (flip)                                │
│  image    : -2  ─ ─ ─ ─▶ -1  ────────────▶ 0         │
└──────────────────────────────────────────────────────┘
```

The map is a bijection: any path from `-2` to `0` must cross `-1`, so
it has a first-touch step and flipping back recovers the original.

**Step 3 — count the images.** A path of `2k` steps from `-2` to `0`
rises by 2 net, so it has `k+1` up-steps and `k-1` down-steps, giving
`C(2k, k-1)` of them.

**Step 4 — subtract.**

```
Catalan(k) = C(2k, k) − C(2k, k−1)
           = C(2k, k) · ( 1 − k/(k+1) )
           = C(2k, k) / (k + 1)
```

**Read it as:** all balanced-height paths, minus the ones that sneak
below the floor, collapses to one binomial divided by `k + 1`.

- `C(a, b)` — binomial coefficient, "a choose b"
- `k` — half the length, `k = n/2`

**Worked example, n = 6 so k = 3.** `C(6,3) = 20`, `C(6,2) = 15`, so
`20 − 15 = 5`. The closed form agrees: `20 / 4 = 5`. That is the
sample answer.

**Step 5 — divide without dividing.** `10⁹ + 7` is prime, so by
Fermat's little theorem `a^(p−1) ≡ 1`, hence `a⁻¹ ≡ a^(p−2) (mod p)`.
Use the `power` / `inv` helpers from 00-Java-Toolkit.md §6.

**Invariant.** After building `fact[0..n]`, `fact[i]` is `i!` reduced
mod `10⁹ + 7`; every later value is formed only by multiplication and
`inv`, so nothing ever leaves the residue field.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        if ((n & 1) == 1) {       // odd length can never balance
            io.println(0);
            io.flush();
            return;
        }
        int k = n / 2;
        long[] fact = new long[n + 1];
        fact[0] = 1;
        for (int i = 1; i <= n; i++) {
            fact[i] = fact[i - 1] * i % MOD;
        }
        // Catalan(k) = (2k)! / (k! * k! * (k+1))
        long ans = fact[n];
        long d = fact[k] * fact[k] % MOD * (k + 1) % MOD;
        ans = ans * inv(d) % MOD;   // one modpow, not three
        io.println(ans);
        io.flush();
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

    static long inv(long a) { return power(a, MOD - 2, MOD); }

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
| Enumerate strings | `O(2ⁿ · n)` | `O(n)` | dead past `n ≈ 40` |
| Height DP | `O(n²)` | `O(n)` rolling | `10¹²` ops — TLE |
| Catalan + Fermat | `O(n + log MOD)` | `O(n)` | ~10⁶ ops — AC |

## 7. Gotchas

- **Odd `n` prints 0, not 1.** Easy to forget when you jump straight to
  the Catalan formula; `n/2` silently truncates and you print a number
  for a case with no sequences at all.
- **`long` everywhere in the modular chain.** `fact[k] * fact[k]` is up
  to `10¹⁸`, which fits a `long` and overflows an `int` by nine orders
  of magnitude. Reduce after every single multiply.
- **Fold the three divisions into one.** `k!·k!·(k+1)` is one modular
  inverse instead of three `power` calls — 3× fewer `log MOD` loops,
  and it removes any chance of forgetting one `% MOD`.
- **Allocate `n + 1` longs, not `n`.** You index `fact[n]` directly.

## 8. Interview angle

- The probe is **"why is it Catalan?"** — not the formula. Say: map the
  string to a ±1 walk, count unconstrained walks, kill the bad ones by
  reflecting across `h = −1`. That three-sentence answer is the whole
  interview.
- The follow-up is almost always **"now count sequences of length `n`
  with a fixed prefix"** — that is CSES 2187, the next file, and it is
  where the plain Catalan number stops being enough.
- **"How do you divide mod p?"** Fermat for prime moduli, extended
  Euclid for general ones, and an `inv[1..n]` table in `O(n)` when many
  inverses are needed. Transfers to LC 96 and LC 22.
