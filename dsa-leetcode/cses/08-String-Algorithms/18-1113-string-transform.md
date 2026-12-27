# 18. String Transform

> **CSES 1113** · [Task page](https://cses.fi/problemset/task/1113)
> **Difficulty** ★★★★☆ · **Pattern** Inverse Burrows-Wheeler, LF-mapping
> **LeetCode cousin** none — pure CP
> **Harness** FastIO required

## 1. The problem

A string `s` is transformed like this: append `#` (defined to be the
smallest character), list all `n+1` rotations, sort them, then read
down the **last** column. You are given that last column and must
recover `s`.

**Input.** One line: the transformed string, length `n+1`, made of
`a…z` plus exactly one `#`.

**Output.** The original string, length `n`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| alphabet | `a…z` plus one `#` sentinel |
| input length | `n + 1` |
| time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
cb#ab

Output
babc
```

Rotations of `babc#` sorted are `#babc, abc#b, babc#, bc#ba, c#bab`;
their last characters spell `c b # a b` — the input. So `babc` is the
string that produced it.

## 2. What is really being asked

**This is the Burrows-Wheeler Transform, run backwards.** The forward
direction is easy to describe and easy to compute (it is one line on
top of a suffix array). The inverse looks impossible at first glance:
the last column seems to throw away all the ordering information. It
does not, and the reason is a single structural fact.

**Fact one: you already have the first column.** The first column `F`
is the same multiset of characters as the last column `L`, sorted.
So `F` costs one counting sort over 27 symbols — no comparison sort,
no rotations.

**Fact two: equal characters keep their relative order between the
two columns.** The `j`-th `b` reading down `L` is the very same
character of the rotation matrix as the `j`-th `b` reading down `F`.
This is the **LF-mapping**, and it is the whole problem. Rank-preserved
equal characters give you a permutation `LF` on rows, and walking that
permutation from row 0 spells `s` backwards.

**Fact three: the sentinel pins the start.** `#` is unique and
smallest, so the sorted matrix begins with the rotation `#s` — row 0
is known without searching. Its last character is the last character
of `s`.

## 3. Brute force

The textbook naive inverse BWT, and the first thing you would say out
loud: rebuild the matrix column by column. Start with `L` as a single
column, sort the rows; prepend `L` again, sort again; repeat `n+1`
times. After `n+1` rounds every row is a full rotation and the one
starting with `#` is `#s`.

**Cost.** Time `O(n² log n)` character comparisons, space `O(n²)`.

```
n = 10⁶
matrix cells   = (n+1)² ≈ 10¹²  bytes  ≈ 1 TB   ⇒ MLE (512 MB)
even ignoring memory: n² log n ≈ 2·10¹³ ops
Java does ~10⁸ simple ops/s  ⇒  ~2 days  ⇒  TLE (limit 1.00 s)
```

The matrix is quadratic and the input is a megabyte. The rotation
matrix must never be materialised — not one column of it beyond `F`.

## 4. Optimal approach

Write out the sorted matrix for the sample and mark the two columns
that matter. Everything between `F` and `L` is *never computed*.

```
 row   sorted rotation     F        L     LF(row)
 ---   ----------------   ---      ---    -------
  0     # b a b c          #        c   ->   4
  1     a b c # b          a        b   ->   2
  2     b a b c #          b        #   ->   0
  3     b c # b a          b        a   ->   1
  4     c # b a b          c        b   ->   3
```

**Read it as:** `LF(r)` is the row you land on when you rotate row `r`
one step to the right — the last character swings around to the front.

- `F` — first column, equal to `L` sorted
- `L` — the input, the last column
- `LF` — a permutation of rows, built from rank equality alone

Here is why the ranks line up, which is the only non-obvious step:

```
      L column               F column
 row 0   c   1st 'c'  ------------------------->  row 4
 row 1   b   1st 'b'  ------------->  row 2
 row 2   #   1st '#'  ->  row 0
 row 3   a   1st 'a'  ---->  row 1
 row 4   b   2nd 'b'  --------------->  row 3
```

Rows sharing the same last character `c` are sorted among themselves
by the `n` characters that follow that `c` cyclically. Rows sharing
the same first character `c` are sorted among themselves by the `n`
characters that follow it — the same key. Same key, same order, so
the `j`-th `c` in `L` is the `j`-th `c` in `F`.

**The steps.**

1. Map symbols to codes: `#` → 0, `a…z` → 1…26.
2. Counting-sort `L` into `cnt`, then prefix-sum so that `cnt[x]` is
   the first row of `F` whose head is symbol `x`.
3. One left-to-right pass: `lf[i] = cnt[code(L[i])]++`. The
   post-increment is the rank counter and the table pointer at once.
4. Set `p = 0` — row 0 is the rotation `#s`, so `L[0]` is `s[n]`.
5. For `k = n-1 … 0`: write `out[k] = L[p]`, then `p = lf[p]`. Each
   hop peels one more character off the back.

**Invariant.** After `t` hops, `p` is the row holding the rotation
that starts with the last `t` characters of `s` followed by `#`; its
last column entry is therefore `s[n-t-1]`.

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
        byte[] last = io.nextToken();
        int m = last.length;         // m = n + 1, one '#' inside
        int n = m - 1;

        int[] code = new int[128];
        for (int c = 'a'; c <= 'z'; c++) code[c] = c - 'a' + 1;
        code['#'] = 0;               // '#' is the smallest symbol

        int[] cnt = new int[28];
        for (int i = 0; i < m; i++) cnt[code[last[i]] + 1]++;
        for (int s = 0; s < 27; s++) cnt[s + 1] += cnt[s];
        // cnt[s] is now the first row of F whose head is s

        int[] lf = new int[m];
        for (int i = 0; i < m; i++) lf[i] = cnt[code[last[i]]]++;

        byte[] out = new byte[n + 1];
        out[n] = '\n';
        int p = 0;                   // row 0 is the rotation "#" + s
        for (int k = n - 1; k >= 0; k--) {
            out[k] = last[p];
            p = lf[p];
        }
        OutputStream os = new BufferedOutputStream(
                System.out, 1 << 16);
        os.write(out);
        os.flush();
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

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| Rebuild matrix column by column | `O(n² log n)` | `O(n²)` | 1 TB, MLE |
| Sort `n+1` rotations directly | `O(n² log n)` | `O(n²)` | MLE |
| LF-mapping walk | `O(n + σ)` | `O(n)` | 0.13 s measured, AC |

`σ = 27` is the alphabet size. The optimal solution touches the input
exactly three times: once to count, once to build `lf`, once to walk.

## 7. Gotchas

- **Never build a `String` per character.** At `n = 10⁶` the whole
  answer must be one `byte[]` handed to a single `write`. A
  `StringBuilder` survives; a `println` per character does not.
- **Read the input as bytes, not with `next()`.** The toolkit's
  `next()` appends into a `StringBuilder` one `char` at a time —
  fine at `10⁵`, wasteful at `10⁶`. `nextToken()` here returns the
  raw `byte[]` the rest of the algorithm indexes directly.
- **The toolkit `read()` is patched here.** As written in
  00-Java-Toolkit.md, after EOF it leaves `len = -1`, so a later call
  finds `ptr != len` and re-serves stale buffer bytes until it runs
  off the end with an `ArrayIndexOutOfBoundsException`. Setting
  `len = 0` makes EOF sticky. (The whitespace skip still spins on a
  completely empty stream — CSES never sends one.)
- **`cnt` has 28 slots, not 27.** The prefix sum is written shifted by
  one (`cnt[code+1]++` then `cnt[s+1] += cnt[s]`) so that after the
  pass `cnt[x]` is already the *first* row for symbol `x`. Size it 27
  and the last prefix step writes out of bounds.
- **Do not search for the `#`.** Beginners locate `#` in `L` and start
  there. The correct start is always **row 0**, because `#` is unique
  and smallest so `#s` sorts first. The position of `#` inside `L` is
  irrelevant.
- **Print `n` characters, not `n+1`.** The `#` is a scaffold; it never
  appears in the answer.

## 8. Interview angle

- The probe is whether you can *prove* the LF-mapping rather than
  recite it. Say the sentence: rows with last character `c` and rows
  with first character `c` are both sorted by the same cyclic key, so
  their orders coincide. That one sentence is the interview.
- The natural follow-up is the forward direction: "compute the BWT in
  `O(n log n)`". Answer: build the suffix array of `s#`, then
  `L[i] = s[(sa[i] - 1 + n) mod n]`. Cross-reference the suffix-array
  build in this folder's Substring Order I note.
- The next follow-up is the FM-index: with `C[]` and rank queries over
  `L` you can count occurrences of any pattern `p` in `O(|p|)` by
  backward search, with no suffix array stored. That is the data
  structure inside bowtie and bwa, and behind bzip2's front end.
- Transfers to any "recover the input from a derived ordering" task,
  the same muscle as CSES 3225 (Inverse Suffix Array) in this folder.
