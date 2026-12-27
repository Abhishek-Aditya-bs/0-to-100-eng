# 03. Exponentiation II

> **CSES 1712** · [Task page](https://cses.fi/problemset/task/1712)
> **Difficulty** ★★★☆☆ · **Pattern** Fermat reduction of the exponent
> **LeetCode cousin** Super Pow (LC 372) — same "the exponent is too
> big to hold" shape, digit-wise instead of tower-wise
> **Harness** FastIO required

---

## 1. The problem

Given `n` triples `(a, b, c)`, print `a^(b^c) mod (10⁹+7)`. The tower
is right-associative — compute `b^c` first. `0⁰ = 1` by convention.

**Input.** First line `n`; then `n` lines with `a`, `b`, `c`.
**Output.** `n` lines, one per triple.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `a`, `b`, `c` | `0 ≤ a, b, c ≤ 10⁹` |
| Modulus | `10⁹ + 7`, prime |
| Time limit | 1.00 s |

**Example.**

```
Input
3
3 7 1
15 2 2
3 4 5

Output
2187
50625
763327764
```

`3^(7¹) = 3⁷ = 2187` and `15^(2²) = 15⁴ = 50625` are small enough to
print raw; `3^(4⁵) = 3¹⁰²⁴` has 489 digits, so only its remainder
survives.

---

## 2. What is really being asked

**File 02 shrank the answer; this file must shrink the exponent.**
`b^c` can have nine billion digits — it cannot be computed, stored or
passed to `power`. The question is: *modulo what may an exponent be
reduced?*

**Not `p`. Fermat's little theorem is the licence, and it names
`p − 1`.**

```
Fermat:   a^(p−1) ≡ 1 (mod p)     for p prime, p ∤ a
hence     a^e     ≡ a^(e mod (p−1)) (mod p)
```

**Read it as:** raising `a` to the power `p − 1` gets you back to `1`,
so exponents live on a clock of size `p − 1` even though values live on
a clock of size `p`. Two different moduli, one line apart.

- `p ∤ a` — read "p does not divide a"; the theorem is false without it
- `p = 10⁹+7` ⇒ the exponent clock is `p − 1 = 10⁹+6`
- `10⁹+6` is even and very composite — it need not be prime for this

**So the shape is two nested fast powers.** Inner: `b^c mod (p−1)`.
Outer: `a^that mod p`. Each is the `power` helper from
00-Java-Toolkit.md §6, called with a *different modulus*.

**The one gap is `a = 0`,** the only value in range with `p | a`.

---

## 3. Brute force

**The honest first idea: compute `e = b^c` into a `long`, then call
`power(a, e, MOD)`.** It is what everybody writes, it passes the first
sample line, and it is wrong for the third.

**Cost.** Time `O(n log c)`, space `O(1)` — the complexity is fine. It
is the *arithmetic* that fails.

```
b = c = 10⁹  ⇒  b^c = 10^(9·10⁹)   (≈ 9 billion digits)
max long     = 9 223 372 036 854 775 807   (≈ 9.2·10¹⁸)
even b^c = 4⁵ = 1024 is fine, but 2^64 wraps to 0 silently
```

**Read it as:** the exponent overflows the `long` long before the
values do, and Java wraps without a signal — the program prints a
confident wrong answer instead of crashing.

---

## 4. Optimal approach

Two clocks, stacked. The exponent lives on the smaller one:

```
 b, c ─▶┌─ inner power, mod p−1 = 1e9+6 ─┐
        └───────────── e ────────────────┘
                       │
  a  ──▶┌─ outer power, mod p   = 1e9+7 ─┐──▶ answer
        └────────────────────────────────┘
```

**Worked numeric example — small enough to check by hand.** Take
`p = 7`, so the exponent clock is `p − 1 = 6`. Compute `3^(2⁵) mod 7`:

```
inner:  2⁵ = 32,  32 mod 6 = 2
outer:  3² = 9,   9 mod 7  = 2
check:  powers of 3 mod 7 cycle 3, 2, 6, 4, 5, 1 with period 6
        3³² = (3⁶)⁵ · 3² ≡ 1⁵ · 2 = 2  ✓
```

**Read it as:** the period of `3` modulo `7` is exactly `6 = p − 1`, so
only `32 mod 6 = 2` of the 32 multiplications can ever matter; the
other 30 cancel in blocks of six.

- reducing `32 mod 7 = 4` instead gives `3⁴ = 81 ≡ 4`, wrong — that is
  the classic bug, in miniature

**The steps.**

1. Read `a`, `b`, `c`.
2. If `a = 0`: the answer is `1` when `b = 0` and `c > 0`, else `0`.
3. Otherwise `e = power(b, c, p−1)`.
4. Answer `= power(a, e, p)`.

**Invariant.** `e` is congruent to the true exponent `b^c` modulo
`p − 1`, and `a` is a unit modulo `p`, so `a^e` and `a^(b^c)` land on
the same residue.

**The `a ≠ 0` branch needs no other special case.** `b = c = 0` gives
`power(0,0,p−1) = 1` and `a¹ = a`; `b = 0, c > 0` gives `0` and
`a⁰ = 1`. Both match `0⁰ = 1`. The conventions line up by themselves.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static final int PHI = MOD - 1;    // exponent clock (Fermat)

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        while (n-- > 0) {
            int a = io.nextInt();
            int b = io.nextInt();
            int c = io.nextInt();
            long ans;
            if (a == 0) {
                // b^c is 0 only when b = 0 and c > 0, and 0^0 = 1
                ans = (b == 0 && c > 0) ? 1 : 0;
            } else {
                long e = power(b, c, PHI);   // b^c mod (p-1)
                ans = power(a, e, MOD);      // a^e  mod p
            }
            io.println(ans);
        }
        io.flush();
    }

    // binary exponentiation (00-Java-Toolkit.md §6)
    static long power(long b, long e, long m) {
        long r = 1;
        b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
            e >>= 1;
        }
        return r;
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

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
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
| `long e = b^c` then power | `O(n log c)` | `O(1)` | silent overflow, WA |
| Fermat + two powers | `O(n log c)` | `O(1)` | ~6·10⁶ ops, AC |

Two `power` calls per line, ≤ 30 squarings each: `6·10⁶` `long`
multiplications. The I/O dominates.

---

## 7. Gotchas

- **Reducing the exponent mod `p` instead of `p − 1`** is *the* bug
  here: it passes tiny samples and fails everything else.
- **`a = 0` is not covered by Fermat** (it needs `p ∤ a`). Test
  `0 0 5` → `1` (the tower is `0⁰`) and `0 0 0` → `0` (the tower is
  `0¹`) before submitting.
- **The general rule is Euler, not Fermat.** For composite `m`,
  `a^e ≡ a^(e mod φ(m) + φ(m)) (mod m)` once `e ≥ log₂ m`; the
  `+ φ(m)` rescues `gcd(a, m) ≠ 1`. Not needed here.
- **`10⁵` lines in and out.** FastIO plus one flush (traps 1 and 2).

---

## 8. Interview angle

- **What is probed:** whether you know *which* modulus governs the
  exponent. Saying "Fermat, so exponents are mod `p − 1`" inside ten
  seconds is the whole signal; the code is then mechanical.
- **The follow-up:** "modulus not prime?" — Euler with `φ(m)`, plus
  the `+ φ(m)` lifting rule. Then "tower `a^b^c^d`?" — recurse modulo
  `φ(φ(m))`; iterated `φ` hits `1` in `O(log m)` steps, so it ends.
- **Transfers to:** LC 372, and any problem where a counting argument
  produces an exponent — build it modulo `p − 1` from the start.
