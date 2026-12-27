# 01. Shortest Subsequence

> **CSES 1087** · [Task page](https://cses.fi/problemset/task/1087)
> **Difficulty** ★★★☆☆ · **Pattern** Greedy block partition, alphabet 4
> **LeetCode cousin** Shortest Way to Form String (1055)
> **Harness** FastIO required

---

## 1. The problem

You are given one DNA string `s` over the alphabet `{A, C, G, T}`.
Print the **shortest** string over the same alphabet that is **not a
subsequence** of `s`. If several shortest strings work, print any one.

A subsequence is what is left after deleting characters, without
reordering: `AGT` is a subsequence of `ACGTA`, `TG` is not.

**Input** — one line: the DNA sequence, `n` characters.

**Output** — one line: any shortest non-subsequence.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Alphabet | `{A, C, G, T}`, size 4 |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
ACGTACGT     AAA
```

Every single letter and every pair is a subsequence here, so 3 is the
floor. `AAA` needs three increasing `A` positions and there are only
two. Our program prints `TTA` — also length 3, also not a subsequence,
equally accepted.

---

## 2. What is really being asked

**Classify it first: this is not a string-algorithms problem.** No
matching, no period, no palindrome — nothing here wants KMP, Z, a
suffix automaton or a trie. It is a **greedy construction**, sitting
next to [14 — Construction Problems] rather than
[08 — String Algorithms]; the only string machinery it borrows is the
two-pointer subsequence check from [02 — Sorting and Searching].

**The object underneath is a partition of `s` into blocks.** Ask what
it costs `s` to absorb one character of an arbitrary query. To survive
*every* possible first character, `s` must contain all four letters —
and the cheapest place to pay is the shortest prefix holding all four.
A second arbitrary character costs a second such stretch.

**So the length is a counting question.** How many disjoint
consecutive stretches of `s` hold all four letters? If that count is
`k`, then `s` absorbs any `k` characters, but the leftover tail after
the last stretch is missing a letter — one more character defeats it.
The answer has length `k + 1`.

**And the witness falls out of the same scan.** No second pass, no DP
table, no memory beyond a 4-bit mask — the count and the string it
certifies come out together.

---

## 3. Brute force

**The honest first idea.** "Shortest string with a property" means BFS
over strings: test all length-1 strings, then all length-2, and so on.
Testing "is `t` a subsequence of `s`" is the two-pointer walk, `O(n)`.

**Cost.** Time `O(4ᴸ · n)` where `L` is the answer length, space
`O(L)`.

```
worst case s = ACGTACGT…ACGT  with n = 10⁶
⇒ 250 000 complete four-letter stretches
⇒ answer length L = 250 001

even a tiny L = 10 costs 4¹⁰ · n = 10⁶ · 10⁶ = 10¹²
Java does ~10⁸ simple ops/s ⇒ ~10⁴ s ⇒ TLE (limit 1.00 s)
```

**Read it as:** the candidate space is exponential in an answer length
that is itself linear in `n`. Enumeration is not slow — it is
impossible. This brute force cannot be tuned, only replaced.

- `4ᴸ` — number of DNA strings of length `L`
- `L` — the answer length, up to `n/4 + 1`

**The natural repair.** Build the *subsequence automaton*: `nxt[i][c]`
is the smallest index `j ≥ i` with `s[j] = c`, or `n` if there is none.
Let `f(i)` be the answer for the suffix `s[i…]`:

```
f(i) = 1                     if nxt[i][c] = n for some letter c
f(i) = 1 + min over c of f(nxt[i][c] + 1)   otherwise
```

**Read it as:** to defeat the suffix at `i`, spend one character `c`;
the suffix advances past the first `c` it can find; recurse, taking the
letter that wins fastest.

- `nxt[i][c]` — position of the first `c` at or after index `i`
- `f(i)` — answer length for the suffix beginning at `i`

`O(4n)` time and **correct** — give this if you cannot see the greedy.
But it stores `4n = 4·10⁶` ints (16 MB) plus a parent array, and it
hides the reason. §4 shows `f` collapses to a block count.

---

## 4. Optimal approach

Scan left to right with a 4-bit mask of letters seen. The moment the
mask holds all four, close a **block**, record the letter that closed
it, and reset the mask to empty.

```
s = A A C G G T T C A

    ┌──── block 1 ────┐ ┌── tail ──┐
    A  A  C  G  G  T   T  C  A
    ▲  ▲  ▲  ▲     ▲
   {A}{A}{AC}{ACG} {ACGT} ← full, close here

  block 1 closed by 'T'   → answer char 1 = T
  tail = T C A, mask {A,C,T}, missing G
                          → answer char 2 = G

  answer = TG        (length k + 1 = 1 + 1 = 2)
```

**Read it as:** one block equals one character the string can survive;
the unfinished tail is the hole you push the last character through.

Check `TG` by hand: the first `T` sits at index 5; after it `s` holds
only `T C A`, no `G`. Every single letter *is* a subsequence, so 2 is
optimal.

**The reasoning, in four steps.**

1. **Blocks give a lower bound.** Say the scan closes `k` blocks. Take
   any string `t` of length `k`: match `t[1]` inside block 1 (it holds
   all four letters), `t[2]` inside block 2, and so on. The blocks are
   disjoint and in order, so that is a valid embedding. **Every string
   of length `k` is a subsequence** — the answer is at least `k + 1`.

2. **The construction.** Let `c_i` be the letter that *closed* block
   `i`, and `c_{k+1}` any letter missing from the tail (the tail is
   incomplete, so one exists). Output `t = c_1 c_2 … c_k c_{k+1}`.

3. **Why `t` is not a subsequence.** Subsequence matching is safely
   greedy: taking the earliest match for each character is never worse
   than any other choice. Because each block is *minimal* — it closes
   the instant the mask fills — the letter `c_i` appears **nowhere else
   inside block `i`**. So the earliest `c_i` the matcher can find, once
   its cursor is at the start of block `i`, is that block's last
   position. By induction the cursor ends at the end of block `k`, and
   `c_{k+1}` is missing from what remains. No match.

4. **So `k + 1` is both a lower bound and achieved** — it is the
   answer, and `t` is a valid witness.

**Invariant.** After processing `s[0…i]`, `ans` is not a subsequence of
`s[0…i]`, `mask` is the set of letters seen since the last close, and
`|ans| - 1` is the number of complete blocks in `s[0…i]`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final char[] LET = {'A', 'C', 'G', 'T'};

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        String s = io.next();
        StringBuilder ans = new StringBuilder();
        int mask = 0;                 // letters seen in this block
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            mask |= 1 << code(ch);
            if (mask == 0b1111) {     // block closes right here
                ans.append(ch);       // its closing letter is new
                mask = 0;
            }
        }
        for (int b = 0; b < 4; b++) { // tail misses some letter
            if ((mask >> b & 1) == 0) {
                ans.append(LET[b]);
                break;
            }
        }
        io.println(ans);
        io.flush();
    }

    static int code(char c) {
        if (c == 'A') return 0;
        if (c == 'C') return 1;
        if (c == 'G') return 2;
        return 3;                     // 'T'
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| Enumerate by length | `O(4ᴸ·n)` | `O(L)` | hopeless |
| Automaton DP | `O(4n)` | `O(4n)` ints | AC, ~16 MB |
| Greedy blocks | `O(n)` | `O(1)` extra | AC, instant |

The greedy is one pass with one `int` of state; the output itself (up
to `n/4 + 1` characters) is the largest thing it allocates.

---

## 7. Gotchas

- **The last character comes from the tail's mask, not from `s`.**
  If `s` contains all four letters, "a letter absent from `s`" does not
  exist — but a letter absent from the *unfinished tail* always does,
  because the tail never filled the mask.
- **Reset the mask to `0` on close, do not carry letters over.**
  Carrying them makes blocks overlap, undercounts `k`, and produces a
  string that *is* a subsequence.
- **The closing letter, not the block's first letter.** Appending
  `s[start of block]` breaks step 3: that letter can reappear later in
  the block, the matcher finds it early, and the induction collapses.
- **`n = 10⁶` needs the byte reader** (trap 1 in 00-Java-Toolkit.md).
  Reading the line once into a `String` is fine; stepping a `Reader`
  character by character is not.
- **`n = 1`.** No block closes, the mask holds one letter, and you
  print one letter — verify the answer is never empty.

---

## 8. Interview angle

- **The probe is "why is the lower bound tight?"** Anyone can propose
  the block scan; the interview is won by the two-line argument that
  `k` blocks absorb *any* length-`k` string and that a *minimal* block
  is defeated by its own closing letter. Rehearse both directions.
- **The follow-up is the alphabet.** "Now the alphabet has `σ` letters,
  `σ` up to `10⁵`." The mask becomes a counter plus a `seen[]` array of
  size `σ`, reset lazily with a timestamp array so you do not pay
  `O(σ)` per block. Time stays `O(n + σ)`.
- **The dual follow-up.** "Count distinct subsequences of length `L`"
  or "answer `is t a subsequence of s` for a thousand different `t`"
  both want the subsequence automaton from §3.
- **Transfers to** LeetCode 1055 (Shortest Way to Form String — the
  identical greedy block partition, with the roles of the two strings
  swapped), 392 (Is Subsequence), and 792 (Number of Matching
  Subsequences).
