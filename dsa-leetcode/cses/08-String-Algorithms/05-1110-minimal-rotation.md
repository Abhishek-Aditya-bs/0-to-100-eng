# 05. Minimal Rotation

> **CSES 1110** · [Task page](https://cses.fi/problemset/task/1110)
> **Difficulty** ★★★★☆ · **Pattern** Two-pointer least-rotation scan
> **LeetCode cousin** Orderly Queue (LC 899) — its `k = 1` case
> **Harness** FastIO required

---

## 1. The problem

A rotation is what you get by repeatedly moving the first character to
the end. Among the `n` rotations of the given string, print the
lexicographically smallest one.

**Input.** One line: the string, length `n`, characters `a … z`.

**Output.** One line: the lexicographically minimal rotation.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, string length | `1 ≤ n ≤ 10⁶` |
| Alphabet | `a … z` only |
| Rotations to consider | exactly `n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
acab

Output
abac
```

The four rotations are `acab`, `caba`, `abac`, `baca`. Compared as
strings, `abac` wins: it ties with `acab` on the first `a`, then beats
it with `b` against `c`.

---

## 2. What is really being asked

**Stop thinking about a string and start thinking about a ring.** The
`n` rotations are the `n` places you can cut a circle of `n`
characters. The task is to pick the cut point, not to build strings.

**So the output is one integer in disguise** — the best start index `p`
— and printing is a two-`arraycopy` afterthought. Any approach that
materialises rotations has already lost, because `n` rotations of
length `n` is `10¹²` characters.

**The whole game is eliminating candidates in bulk.** Comparing two
candidate starts `i` and `j` character by character is not wasted work
if a failed comparison kills *many* candidates at once. It does: if the
two candidates agree for `k` characters and then `i` loses, then every
start in `i … i+k` loses too, each to its own shifted partner. That one
lemma turns `O(n²)` into `O(n)` with three integers of state.

**The named alternatives.** Booth (1980) solves this with a modified
KMP failure function over `s + s`; Duval's Lyndon factorisation gives
it as a by-product; a suffix array of `s + s` gives it in `O(n log n)`.
The scan below is the easiest of the four to re-derive under pressure.

---

## 3. Brute force

**The honest first idea:** loop `p = 0 … n−1`, compare the rotation
starting at `p` against the best so far, character by character on a
modular index, and keep the winner.

**Cost.** Time `O(n²)`, space `O(1)` if you never build the strings.

```
candidate starts p = 10⁶
chars compared     = up to n per candidate
total              = 10⁶ × 10⁶ = 10¹² comparisons
Java ≈ 10⁸ ops/s   ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** a million candidates each compared over a million
characters is a trillion operations against a one-second limit.

- the early exit does not rescue it: on `aaa…a` every comparison runs
  the full length before tying
- building the rotations with `s.substring(p) + s.substring(0, p)` is
  strictly worse — `10¹²` bytes of allocation, an instant MLE

---

## 4. Optimal approach

```
        (0)a ──▶ c(1)
          ▲        │
          │        ▼
        (3)b ◀── a(2)

   a rotation = choose a start node, walk the ring n steps
   start 0 : acab      start 2 : abac   ← smallest
   start 1 : caba      start 3 : baca
```

Keep two live candidates `i` and `j` and a match length `k`. Compare
`s[(i+k) mod n]` with `s[(j+k) mod n]`.

- equal → `k++`, both candidates are still alive and still tied
- `i` loses → **`i ← i + k + 1`**, then `k ← 0`
- `j` loses → **`j ← j + k + 1`**, then `k ← 0`
- if the two pointers land on the same index, push `j` forward by one

**Why the jump is `k + 1` and not `1`.** Suppose the starts `i` and `j`
agree for `k` characters and then `s[(i+k) mod n] > s[(j+k) mod n]`.
Take any `d` with `0 ≤ d ≤ k`. The rotations from `i+d` and from `j+d`
agree on their first `k − d` characters — those come from inside the
agreed run — and at offset `k − d` the first one is strictly larger.

```
   rot(i+d) :  … agree … , s[i+k] , ?
   rot(j+d) :  … agree … , s[j+k] , ?
                            ^ here rot(i+d) is already bigger
```

**Read it as:** every start in the block `i … i+k` is beaten by the
start exactly `j − i` places later, so none of them can be the minimum
and all `k + 1` of them die together.

**The trace on `acab`:**

```
   i=0 j=1 k=0 : s[0]=a < s[1]=c  →  j = 1+0+1 = 2
   i=0 j=2 k=0 : s[0]=a = s[2]=a  →  k = 1
   i=0 j=2 k=1 : s[1]=c > s[3]=b  →  i = 0+1+1 = 2
                 i == j           →  j = 3, k = 0
   i=2 j=3 k=0 : s[2]=a < s[3]=b  →  j = 3+0+1 = 4
   j = n → stop.  answer = min(i, j) = 2  ⇒  "abac"
```

**Invariant.** At the top of every iteration, the minimal rotation
starts at `i` or at `j`. Every update removes only starts proved
non-minimal by the lemma above, so the truth is never discarded.

**Why it is linear.** Every iteration increases `i + j + k` by at least
one: the equal branch adds 1 to `k`, and a losing branch replaces `k`
with `0` while adding `k + 1` to a pointer. Since `i, j ≤ n` and
`k ≤ n`, there are at most `3n` iterations.

**Termination detail.** The loop must also stop when `k` reaches `n`.
On `aaaa` the two candidates never disagree, `k` grows forever, and
without that guard the program hangs. When it fires, the two rotations
are identical, so `min(i, j)` is still a correct answer.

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

        int i = 0, j = 1, k = 0;
        while (i < n && j < n && k < n) {
            byte a = s[(i + k) % n], b = s[(j + k) % n];
            if (a == b) { k++; continue; }
            if (a > b) i += k + 1; else j += k + 1;
            if (i == j) j++;              // never let them collide
            k = 0;
        }
        int p = Math.min(i, j);           // the winning cut point

        byte[] out = new byte[n + 1];
        System.arraycopy(s, p, out, 0, n - p);
        System.arraycopy(s, 0, out, n - p, p);
        out[n] = '\n';
        System.out.write(out, 0, n + 1);  // raw bytes, one syscall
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
| Compare all `n` rotations | `O(n²)` | `O(1)` | ~10⁴ s — TLE |
| Sort all rotations | `O(n² log n)` | `O(n²)` | MLE, then TLE |
| Suffix array of `s + s` | `O(n log n)` | `O(n)` | ~0.8 s — tight |
| Two-pointer least rotation | `O(n)` | `O(n)` | ~0.05 s — AC |

The suffix-array row is honest but a trap in Java: the doubling build
allocates several `2n`-sized `int[]`s and the constant is large enough
that a 1.00 s limit at `n = 10⁶` becomes a coin flip.

---

## 7. Gotchas

- **`if (i == j) j++` is not cosmetic.** Without it the pointers can
  land on the same start, every comparison ties, `k` runs to `n`, and
  you return a start that was never actually compared to anything.
- **The `k < n` guard stops the hang on periodic input.** `aaaa` never
  produces a mismatch; the guard is the only thing that ends the loop.
- **Return `min(i, j)`, not `i`.** The loop exits as soon as *either*
  pointer runs past `n`, and the survivor is the answer — which is the
  smaller index precisely because the other one is `≥ n`.
- **Index modulo `n`, always.** `s[i + k]` without the `% n` is an
  `ArrayIndexOutOfBoundsException` waiting for the first candidate that
  wraps, and on CSES that is a runtime error, not a wrong answer.
- **Never build the output with `String` concatenation.** Two
  `System.arraycopy` calls into one `byte[]` and a single
  `System.out.write` — `sb.append` per character costs 10× more.
- **`n = 1` must work.** Then `j = 1 = n`, the loop body never runs,
  and `min(0, 1) = 0` prints the character. Check it before submitting.

---

## 8. Interview angle

- **The probe is the `k + 1` jump.** Interviewers accept the two-pointer
  loop only if you can say why a whole block of candidates dies at
  once. Draw the two aligned rotations and point at the column where
  one is already larger — that picture is the entire proof.
- **The follow-up is canonical forms.** "Are these two strings
  rotations of each other?" — compute both minimal rotations and
  compare, or use the cheaper trick that `b` is a rotation of `a` iff
  `|a| = |b|` and `b` is a substring of `a + a` (which is file `02`,
  KMP, applied to a doubled text). That is LC 796.
- **The names to drop:** Booth's algorithm solves this with a KMP
  failure function on `s + s`; Duval's algorithm computes the Lyndon
  factorisation and hands you the least rotation for free. A Lyndon
  word is a string strictly smaller than all of its own rotations —
  exactly the fixed point this problem is searching for.
- **Transfers to:** Orderly Queue (LC 899 — with `k = 1` the answer
  *is* the minimal rotation), Rotate String (LC 796), and any
  necklace-canonicalisation or cycle-isomorphism question.
