/* RLEIoTSystem.java
   Versão com melhorias de robustez no input de caminho e validação de existência.
   - Remove aspas iniciais/finais do path inserido pelo usuário
   - Verifica Files.exists antes de tentar ler
   - Mensagens de erro mais claras
   Mantém: MergeSort manual e MinHeap conforme solicitado.
*/

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.CRC32;

class RunEntry {
    public int value;
    public int length;
    public RunEntry(int value, int length) { this.value = value; this.length = length; }
}

class MergeSorter {
    public List<RunEntry> mergeSort(List<RunEntry> list, Comparator<RunEntry> cmp) {
        if (list.size() <= 1) return list;
        int mid = list.size() / 2;
        List<RunEntry> left = mergeSort(new ArrayList<>(list.subList(0, mid)), cmp);
        List<RunEntry> right = mergeSort(new ArrayList<>(list.subList(mid, list.size())), cmp);
        return merge(left, right, cmp);
    }
    private List<RunEntry> merge(List<RunEntry> left, List<RunEntry> right, Comparator<RunEntry> cmp) {
        List<RunEntry> res = new ArrayList<>();
        int i = 0, j = 0;
        while (i < left.size() && j < right.size()) {
            if (cmp.compare(left.get(i), right.get(j)) <= 0) res.add(left.get(i++));
            else res.add(right.get(j++));
        }
        while (i < left.size()) res.add(left.get(i++));
        while (j < right.size()) res.add(right.get(j++));
        return res;
    }
}

class MinHeap {
    private RunEntry[] heap;
    private int size;
    public MinHeap(int capacity) { heap = new RunEntry[capacity + 1]; size = 0; }
    public int size() { return size; }
    public void offer(RunEntry entry) {
        if (size == 0 || size + 1 < heap.length) {
            heap[++size] = entry; siftUp(size); return;
        }
        // heap full: compara com raiz
        if (entry.length > heap[1].length) {
            heap[1] = entry; siftDown(1);
        }
    }
    public RunEntry poll() {
        if (size == 0) return null;
        RunEntry res = heap[1];
        heap[1] = heap[size--];
        heap[size+1] = null;
        siftDown(1);
        return res;
    }
    public RunEntry peek() { return size == 0 ? null : heap[1]; }
    private void siftUp(int idx) {
        while (idx > 1) {
            int parent = idx / 2;
            if (heap[parent].length <= heap[idx].length) break;
            swap(parent, idx); idx = parent;
        }
    }
    private void siftDown(int idx) {
        while (true) {
            int left = idx * 2, right = left + 1, smallest = idx;
            if (left <= size && heap[left].length < heap[smallest].length) smallest = left;
            if (right <= size && heap[right].length < heap[smallest].length) smallest = right;
            if (smallest == idx) break;
            swap(idx, smallest); idx = smallest;
        }
    }
    private void swap(int a, int b) { RunEntry tmp = heap[a]; heap[a] = heap[b]; heap[b] = tmp; }
    public List<RunEntry> toListDescending() {
        List<RunEntry> list = new ArrayList<>();
        while (size > 0) list.add(poll());
        Collections.reverse(list);
        return list;
    }
}

class RunAnalyzer {
    public List<RunEntry> analyzeRuns(byte[] data) {
        List<RunEntry> runs = new ArrayList<>();
        if (data.length == 0) return runs;
        int current = data[0] & 0xFF; int length = 1;
        for (int i = 1; i < data.length; i++) {
            int v = data[i] & 0xFF;
            if (v == current) length++;
            else { runs.add(new RunEntry(current, length)); current = v; length = 1; }
        }
        runs.add(new RunEntry(current, length));
        return runs;
    }
    public List<RunEntry> topKRunsByHeap(List<RunEntry> runs, int k) {
        MinHeap heap = new MinHeap(k + 1);
        for (RunEntry r : runs) {
            if (heap.size() < k) heap.offer(new RunEntry(r.value, r.length));
            else if (heap.peek() != null && r.length > heap.peek().length) heap.offer(new RunEntry(r.value, r.length));
        }
        return heap.toListDescending();
    }
    public List<RunEntry> sortedRunsByLength(List<RunEntry> runsDesc) {
        MergeSorter ms = new MergeSorter();
        return ms.mergeSort(runsDesc, (a,b) -> Integer.compare(b.length, a.length));
    }
    public Map<Integer, Long> aggregateBySymbol(List<RunEntry> runs) {
        Map<Integer, Long> map = new HashMap<>();
        for (RunEntry r : runs) map.put(r.value, map.getOrDefault(r.value, 0L) + r.length);
        return map;
    }
}

class RLECompressor {
    public void compress(String inputPath, String outputPath) throws Exception {
        inputPath = sanitizePath(inputPath);
        Path p = Paths.get(inputPath);
        if (!Files.exists(p) || !Files.isRegularFile(p)) {
            throw new FileNotFoundException("Arquivo não encontrado: " + inputPath);
        }

        System.out.println("📖 Lendo arquivo: " + inputPath);
        byte[] data = Files.readAllBytes(p);

        long t0 = System.nanoTime();
        RunAnalyzer analyzer = new RunAnalyzer();

        System.out.println("🔍 Analisando runs (O(n))...");
        long tStartRuns = System.nanoTime();
        List<RunEntry> runs = analyzer.analyzeRuns(data);
        long tEndRuns = System.nanoTime();

        System.out.println("📊 Número de runs: " + runs.size());

        System.out.println("🧾 Gerando estatísticas e top runs...");
        long tStartStats = System.nanoTime();
        Map<Integer, Long> aggregated = analyzer.aggregateBySymbol(runs);
        List<RunEntry> runsCopy = new ArrayList<>();
        for (RunEntry r : runs) runsCopy.add(new RunEntry(r.value, r.length));
        List<RunEntry> sortedRunsDesc = analyzer.sortedRunsByLength(runsCopy);
        List<RunEntry> top5 = analyzer.topKRunsByHeap(runs, 5);
        long tEndStats = System.nanoTime();

        System.out.println("🔒 Calculando checksums...");
        CRC32 crc = new CRC32(); crc.update(data); long crc32 = crc.getValue();
        MessageDigest sha = MessageDigest.getInstance("SHA-256"); byte[] sha256 = sha.digest(data);

        System.out.println("📦 Gravando arquivo comprimido: " + outputPath);
        long tStartSave = System.nanoTime();
        saveCompressed(outputPath, data, runs, sortedRunsDesc, top5, crc32, sha256, new File(inputPath).getName(), aggregated);
        long tEndSave = System.nanoTime();
        long t1 = System.nanoTime();

        System.out.printf("⏱️ Tempos (ms): runs=%.3f stats=%.3f save=%.3f total=%.3f%n",
                (tEndRuns - tStartRuns) / 1e6,
                (tEndStats - tStartStats) / 1e6,
                (tEndSave - tStartSave) / 1e6,
                (t1 - t0) / 1e6);

        long originalSize = data.length;
        long compressedSize = new File(outputPath).length();
        double ratio = 100.0 * (1 - (double) compressedSize / originalSize);
        System.out.printf("📊 Original: %d bytes | Comprimido: %d bytes | Taxa: %.2f%%%n",
                originalSize, compressedSize, ratio);
    }

    private void saveCompressed(String path, byte[] data, List<RunEntry> runs, List<RunEntry> sortedRunsDesc,
                                List<RunEntry> topRuns, long crc32, byte[] sha256, String originalName,
                                Map<Integer, Long> aggregatedBySymbol) throws IOException {
        try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(path)))) {
            dos.writeInt(0x524c4530); // "RLE0"
            dos.writeUTF(originalName);
            dos.writeLong(data.length);
            dos.writeLong(crc32);
            dos.write(sha256);
            dos.writeInt(runs.size());
            for (RunEntry r : runs) { dos.writeByte(r.value); dos.writeInt(r.length); }
            dos.writeInt(topRuns.size());
            for (RunEntry r : topRuns) {
                dos.writeByte(r.value); dos.writeInt(r.length);
                long percentScaled = Math.round( (100.0 * r.length / (double) data.length) * 10000 );
                dos.writeLong(percentScaled);
            }
            dos.writeInt(aggregatedBySymbol.size());
            for (Map.Entry<Integer, Long> e : aggregatedBySymbol.entrySet()) {
                dos.writeByte(e.getKey()); dos.writeLong(e.getValue());
            }
        }
    }

    public void decompress(String inputPath, String outputDir) throws Exception {
        inputPath = sanitizePath(inputPath);
        Path p = Paths.get(inputPath);
        if (!Files.exists(p) || !Files.isRegularFile(p)) {
            throw new FileNotFoundException("Arquivo não encontrado: " + inputPath);
        }

        System.out.println("📖 Lendo arquivo comprimido: " + inputPath);
        try (DataInputStream dis = new DataInputStream(new BufferedInputStream(new FileInputStream(inputPath)))) {
            int magic = dis.readInt();
            if (magic != 0x524c4530) throw new IOException("Arquivo inválido (magic mismatch)");
            String originalName = dis.readUTF();
            long originalSize = dis.readLong();
            long expectedCRC32 = dis.readLong();
            byte[] expectedSHA256 = new byte[32]; dis.readFully(expectedSHA256);
            System.out.println("📄 Arquivo original: " + originalName + " (" + originalSize + " bytes)");
            int runsCount = dis.readInt();
            List<RunEntry> runs = new ArrayList<>(runsCount);
            for (int i = 0; i < runsCount; i++) {
                int symbol = dis.readUnsignedByte(); int length = dis.readInt();
                runs.add(new RunEntry(symbol, length));
            }
            int topCount = dis.readInt();
            List<RunEntry> topRuns = new ArrayList<>();
            for (int i = 0; i < topCount; i++) {
                int symbol = dis.readUnsignedByte(); int length = dis.readInt(); long percentScaled = dis.readLong();
                topRuns.add(new RunEntry(symbol, length));
            }
            int aggSize = dis.readInt();
            Map<Integer, Long> aggregated = new HashMap<>();
            for (int i = 0; i < aggSize; i++) {
                int symbol = dis.readUnsignedByte(); long totalLen = dis.readLong(); aggregated.put(symbol, totalLen);
            }
            System.out.println("🔄 Descomprimindo runs...");
            ByteArrayOutputStream baos = new ByteArrayOutputStream((int) originalSize);
            for (RunEntry r : runs) {
                for (int j = 0; j < r.length; j++) baos.write(r.value);
            }
            byte[] decompressed = baos.toByteArray();
            System.out.println("🔍 Validando integridade...");
            CRC32 crc = new CRC32(); crc.update(decompressed); boolean crcValid = (crc.getValue() == expectedCRC32);
            MessageDigest sha = MessageDigest.getInstance("SHA-256"); boolean sha256Valid = Arrays.equals(sha.digest(decompressed), expectedSHA256);
            System.out.println("   CRC32: " + (crcValid ? "✅" : "❌"));
            System.out.println("   SHA-256: " + (sha256Valid ? "✅" : "❌"));
            if (!crcValid || !sha256Valid) System.err.println("⚠️  AVISO: Falha na validação!");
            String outputPath = outputDir + File.separator + originalName;
            Files.write(Paths.get(outputPath), decompressed);
            System.out.println("✅ Arquivo restaurado: " + outputPath);
            System.out.println("📈 Top runs (metadado):");
            for (RunEntry r : topRuns) System.out.printf("   Valor=%d | Comprimento=%d%n", r.value, r.length);
        }
    }

    // Remove aspas iniciais/finais e trim
    public static String sanitizePath(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.length() >= 2) {
            if ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'"))) {
                s = s.substring(1, s.length() - 1).trim();
            }
        }
        return s;
    }
}

public class RLEIoTSystem {
    public static void main(String[] args) {
        if (args.length == 0) runInteractive();
        else runCommandLine(args);
    }

    private static void runCommandLine(String[] args) {
        if (args.length < 2) {
            System.out.println("Uso:");
            System.out.println("  java -cp . RLEIoTSystem compress <arquivo>");
            System.out.println("  java -cp . RLEIoTSystem decompress <arquivo.rle>");
            return;
        }
        RLECompressor compressor = new RLECompressor();
        try {
            String path = RLECompressor.sanitizePath(args[1]);
            if (args[0].equals("compress")) {
                String output = path + ".rle";
                compressor.compress(path, output);
            } else if (args[0].equals("decompress")) {
                String outputDir = new File(path).getParent();
                if (outputDir == null) outputDir = ".";
                compressor.decompress(path, outputDir);
            } else {
                System.out.println("Comando desconhecido: " + args[0]);
            }
        } catch (Exception e) {
            System.err.println("Erro: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void runInteractive() {
        Scanner scanner = new Scanner(System.in);
        RLECompressor compressor = new RLECompressor();
        System.out.println("=".repeat(60));
        System.out.println("🗜️  RLE COMPRESSOR (Run-Length Encoding)");
        System.out.println("=".repeat(60));
        while (true) {
            System.out.println("\n1. Comprimir arquivo");
            System.out.println("2. Descomprimir arquivo");
            System.out.println("3. Sair");
            System.out.print("\nEscolha: ");
            String choiceLine = scanner.nextLine().trim();
            int choice;
            try { choice = Integer.parseInt(choiceLine); }
            catch (Exception e) { System.out.println("Entrada inválida. Digite 1, 2 ou 3."); continue; }
            try {
                if (choice == 1) {
                    System.out.print("Arquivo (sem aspas, ou com aspas válidas): ");
                    String input = RLECompressor.sanitizePath(scanner.nextLine());
                    if (input == null || input.isEmpty()) { System.out.println("Caminho vazio."); continue; }
                    if (!Files.exists(Paths.get(input))) { System.out.println("Arquivo não encontrado: " + input); continue; }
                    String output = input + ".rle";
                    compressor.compress(input, output);
                } else if (choice == 2) {
                    System.out.print("Arquivo .rle (sem aspas, ou com aspas válidas): ");
                    String input = RLECompressor.sanitizePath(scanner.nextLine());
                    if (input == null || input.isEmpty()) { System.out.println("Caminho vazio."); continue; }
                    if (!Files.exists(Paths.get(input))) { System.out.println("Arquivo não encontrado: " + input); continue; }
                    String outputDir = new File(input).getParent(); if (outputDir == null) outputDir = ".";
                    compressor.decompress(input, outputDir);
                } else if (choice == 3) {
                    System.out.println("Saindo..."); break;
                }
            } catch (Exception e) {
                System.err.println("Erro: " + e.getMessage());
            }
            System.out.print("\nPressione ENTER..."); scanner.nextLine();
        }
        scanner.close();
    }
}