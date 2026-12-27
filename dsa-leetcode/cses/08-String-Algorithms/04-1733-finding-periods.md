# 04. Finding Periods

> **CSES 1733** · [Task page](https://cses.fi/problemset/task/1733)
> **Difficulty** ★★★☆☆ · **Pattern** Border-period duality via KMP
> **LeetCode cousin** Repeated Substring Pattern (LC 459)
> **Harness** FastIO required

---

## 1. The problem

A **period** of a string is a prefix that generates the whole string by
being repeated, where the last repetition is allowed to be cut short.
Print the lengths of all periods, in increasing order.

**Input.** One line: the string, length `n`, characters `a … z`.

**Output.** All period lengths in increasing order, space-separated on
one line.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, string length | `1 ≤ n ≤ 10⁶` |
| Alphabet | `a … z` only |
| Answers printed | between 1 and `n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
abcabca

Output
3 6 7
```

`abc` repeated gives `abc|abc|a` — the trailing `a` is a legal partial
block. `abcabc` gives `abcabc|a`. And `n = 7` is always a period, since
the string trivially generates itself with no repetition at all.

---

## 2. What is really being asked

**Unfold the definition into an index condition.** If the prefix of
length `p` generates `s` by repetition, then character `i` and
character `i + p` sit at the same offset inside their blocks, so they
are equal. Conversely, if `s[i] = s[i + p]` for every `i` where both
exist, the first `p` characters determine all the rest. So:

**`p` is a period ⇔ `s[i] = s[i+p]` for all `0 ≤ i < n − p`.**

**Now read that condition sideways.** It says the first `n − p`
characters equal the last `n − p` characters. That is precisely "`n−p`
is a border of `s`" — the object file `03` already knows how to
enumerate.

**So this problem is file `03` with one subtraction.** Every border `b`
gives the period `n − b`; the empty border `b = 0` gives the period
`n`, which is why `n` is always in the answer. And because the KMP link
chain produces borders in *decreasing* order, `n − b` comes out in
*increasing* order for free — no sort anywhere.

---

## 3. Brute force

**The honest first idea:** for each candidate `p = 1 … n`, walk
`i = 0 … n − p − 1` and check `s[i] == s[i+p]`; print `p` if the walk
survives.

**Cost.** Time `O(n²)`, space `O(1)`.

```
candidates p    = n = 10⁶
checks per p    = n − p, so Σ ≈ n²/2 = 5 × 10¹¹
Java ≈ 10⁸ ops/s  ⇒  ~5000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** each candidate period scans most of the string, and
there are a million candidates, so the work is half a trillion
character comparisons against a one-second budget.

- the early `break` on a mismatch does not save you: `aaa…a` has **no**
  mismatches, every `p` survives the full scan, and it is also the case
  that prints the most output
- a tempting shortcut — "only test `p` that divide `n`" — is simply
  wrong, because the last block may be partial (`p = 3` for `n = 7`)

---

## 4. Optimal approach

Slide a copy of the string `p` places to the right. `p` is a period
exactly when the overlapping region agrees, and that region is the
prefix and the suffix of length `n − p`.

```
   s        :  a  b  c  a  b  c  a
   s (+3)   :           a  b  c  a  b  c  a
                        └────────┘  ← the 4 chars that must agree
```

**Read it as:** shifting by `p = 3` leaves an overlap of `n − p = 4`
characters; demanding they agree is demanding that the length-4 prefix
equals the length-4 suffix — i.e. that 4 is a border.

- `n − p` — the overlap length, which is the border length
- shift `p = n` leaves an empty overlap, which always agrees, so `n` is
  always a period and corresponds to the border `0`

For `s = abcabca` the failure function is `[0,0,0,1,2,3,4]`, so the
chain and its translation are:

```
   borders:   pi[6]=4  →  pi[3]=1  →  pi[0]=0   stop
   periods:   7−4 = 3     7−1 = 6     7−0 = 7
              ascending, straight out of the chain
```

**The steps.**

1. Read `s` into a `byte[]` of length `n`.
2. Build `pi` with the standard KMP loop (file `02`, §4).
3. Walk `b = pi[n−1]`, `b = pi[b−1]`, … while `b > 0`, emitting
   `n − b` at every step. These come out strictly increasing.
4. Emit `n` last — that is the `b = 0` end of the chain.
5. One newline, one flush.

**Invariant.** At every step of the walk, `b` is a border of `s`, and
the set of values the walk visits (including the terminal `0`) is
exactly the set of borders of `s` — proved in file `03` §4. The map
`b ↦ n − b` is a bijection from that set onto the set of periods, so
the emitted list is complete and duplicate-free.

**Why no sort is needed.** `pi[b−1] < b` strictly, so `b` falls on
every step and `n − b` rises on every step. The output is already
sorted by construction.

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

        int[] pi = new int[n];            // pi[i] = longest border
        for (int i = 1; i < n; i++) {     //         of s[0..i]
            int j = pi[i - 1];
            while (j > 0 && s[i] != s[j]) j = pi[j - 1];
            if (s[i] == s[j]) j++;
            pi[i] = j;
        }

        // borders descend  =>  periods n-b ascend, already sorted
        for (int b = pi[n - 1]; b > 0; b = pi[b - 1]) {
            io.print(n - b);
            io.print(' ');
        }
        io.print(n);                      // border 0, always valid
        io.println();
        io.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder(1 << 16);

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

        void print(int x)  { sb.append(x); }   // no boxing
        void print(char c) { sb.append(c); }
        void println()     { sb.append('\n'); }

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
| Test every `p` directly | `O(n²)` | `O(1)` | ~5000 s — TLE |
| Test only divisors of `n` | `O(n·d)` | `O(1)` | fast, **wrong** |
| Hash prefix vs suffix | `O(n)` | `O(n)` | AC if double-hashed |
| KMP `pi` + link chain | `O(n)` | `O(n)` | ~0.25 s — AC |

The divisor row is in the table on purpose: it is the most common wrong
answer here, and it passes the sample `abcabca` only by luck of what
you print — `3` does not divide `7`.

---

## 7. Gotchas

- **`n` is always a period and is easy to lose.** It is the `b = 0` end
  of the chain, and the loop condition `b > 0` exits before emitting
  it. The `io.print(n)` after the loop is the whole edge case.
- **A period need not divide `n`.** The final block is allowed to be
  partial; `abcabca` has period 3 with `7 mod 3 = 1` left over.
- **`pi[b − 1]`, never `pi[b]`.** Lengths index positions off by one,
  exactly as in file `03`.
- **Output volume is the real constraint.** `aaa…a` makes every
  `p = 1 … 10⁶` a period — about 6.9 MB of digits. One
  `StringBuilder`, one flush; `println` per number is trap 2 in
  `00-Java-Toolkit.md`.
- **`n = 1` prints `1`.** The chain is empty and only the trailing
  `print(n)` fires. Test it before submitting.
- **Do not build the period list then sort it.** It is already
  ascending; a `10⁶`-element sort costs more than the KMP pass.

---

## 8. Interview angle

- **The probe is the duality itself:** "prove `p` is a period iff `n−p`
  is a border." Do it with the shift picture in §4 — two lines, no
  algebra — and you have shown you understand `pi` rather than
  memorised it.
- **The immediate follow-up: "is the string a repetition of a block?"**
  The smallest period is `q = n − pi[n−1]`. The string is a whole
  number of copies exactly when `q` divides `n`, and then `n/q` is the
  number of copies. That is Repeated Substring Pattern (LC 459) in one
  line, and it is why the divisor shortcut in §6 is so tempting.
- **The name to drop is the Fine-Wilf periodicity lemma:** if `p` and
  `q` are both periods of `s` and `p + q ≤ n + gcd(p, q)`, then
  `gcd(p, q)` is also a period. It is the theorem behind most
  periodicity arguments, including why two short periods force a
  shorter one.
- **Transfers to:** Repeated Substring Pattern (LC 459), Longest Happy
  Prefix (LC 1392), and CSES `03 Finding Borders`, which is this
  problem with the subtraction removed.
