"""Compile the production sampler with the existing NDK and test it on an emulator."""
import argparse
from pathlib import Path
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--ndk", type=Path, required=True)
parser.add_argument("--serial", default="emulator-5554")
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/cpp/edgetts/src/orpheus.cpp").read_text(encoding="utf-8")
start = source.index("static int sample_orpheus_logits(")
end = source.index("\n}\n", start) + 3
test = r'''
int main() {
    constexpr int offset = 128256;
    constexpr int count = 7 * 4096;
    constexpr int first_audio = offset + 10;
    constexpr int last_audio = first_audio + count - 1;
    std::vector<float> logits(last_audio + 1, -100.0f);
    uint64_t rng = 1;
    logits[42] = 10000.0f; // Text must not beat a valid audio token.
    logits[first_audio] = 1.0f;
    logits[last_audio] = 100.0f;
    auto sample = [&](float temperature, int slice) {
        return sample_orpheus_logits(logits.data() + slice, (int)logits.size() - slice,
            slice, offset + 1, offset, count, temperature, 1, &rng);
    };
    for (int slice : {0, offset}) {
        assert(sample(0.0f, slice) == last_audio);
        assert(sample(0.7f, slice) == last_audio);
    }
    logits[offset + 2] = 200.0f;
    assert(sample(0.0f, offset) == offset + 2);
    logits[offset + 1] = 300.0f;
    assert(sample(0.0f, offset) == offset + 1);
    puts("Orpheus sampler boundary, masking, slice and stop tests passed");
}
'''
compiler = args.ndk / "toolchains/llvm/prebuilt/windows-x86_64/bin/clang++.exe"
with tempfile.TemporaryDirectory(prefix="pudinzinho-sampler-") as work:
    work = Path(work)
    cpp = work / "sampler.cpp"
    binary = work / "sampler-test"
    cpp.write_text(
        "#include <algorithm>\n#include <cmath>\n#include <cstdint>\n"
        "#include <cassert>\n#include <cstdio>\n#include <vector>\n"
        + source[start:end] + test,
        encoding="utf-8",
    )
    subprocess.run([str(compiler), "--target=x86_64-linux-android26", "-std=c++17",
                    "-static-libstdc++", str(cpp), "-o", str(binary)], check=True)
    remote = "/data/local/tmp/pudinzinho-sampler-test"
    adb = ["adb", "-s", args.serial]
    try:
        subprocess.run(adb + ["push", str(binary), remote], check=True)
        subprocess.run(adb + ["shell", "chmod", "700", remote], check=True)
        subprocess.run(adb + ["shell", remote], check=True)
    finally:
        subprocess.run(adb + ["shell", "rm", "-f", remote], check=False)
