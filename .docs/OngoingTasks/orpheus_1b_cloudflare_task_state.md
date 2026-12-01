# Quantized Orpheus 1B and Cloudflare hosting - ToDo

- Date time: 2026-11-30 16:12 America/La_Paz
- Task objective: Add a genuinely fewer-parameter Orpheus model, quantized to a GGUF supported by the Android runtime, distributed through Cloudflare with verified size and SHA-256.
- Open questions: Cloudflare account/bucket/domain and delivery access are not configured for this task. Confirm redistribution terms for the selected community checkpoint before publishing; neither candidate API metadata declares a license. Final language coverage and quantization depend on speech tests.
- Shared dependencies and references: D1. Existing app GGML/SNAC runtime, TtsModelCatalog, R2-primary/HF-fallback downloader and benchmark UI; no runtime migration planned. D2. Official llama.cpp converter/quantizer (development tooling): b12868 Windows CPU release and source downloaded under ignored `.local/orpheus-preparation`; Python environment preparation interrupted at user request. No weights converted or uploaded. D3. [Portuguese 1B](https://huggingface.co/Gapeleon/Orpheus-1B-pt) revision `73d637d47dba08d2970c2277b82563871dffb8a5`, 1,294,557,184 parameters; [English 1B](https://huggingface.co/edwindn/orpheus-1b-0.1-finetuned-v3) revision `895c03159d2465b4f84a998792a72d9da51506af`, 1,294,555,136 parameters. Both publish BF16 Safetensors, 16 layers, hidden size 2048; no ready GGUF found.
- Sub-tasks:
    - 4 Cross-device runtime and compression experiments - ToDo
        - Evaluate the user's optimization proposal after establishing sub-task 2 baselines. Verify exact Snapdragon/Dimensity device variants and upstream backend support; benchmark each independent change before combining it. Preserve intelligibility, prosody, cancellation and sustained thermal behavior.
        - Dependencies: See D1–D3; Vulkan/KleidiAI, OpenCL, QNN/ExecuTorch, NeuroPilot/LiteRT and ONNX/XNNPACK are proposals, not approved or installed dependencies. Record verified versions, licenses, SDK access and Android integration plans before adding any.
        - Technology and module changes: Potential native runtime, streaming decoder, Android lifecycle and model-preparation changes; pending measurements and product review.
        - Definition of done:
            - [ ] Each accepted change has reproducible device latency, RTF, memory, thermal and audio-quality comparisons; rejected experiments and limitations are recorded.

## Optimization proposal verification checklist

- Existing implementation: inspect/reuse read-only weight mmap, restricted output-head rows, persistent GGML threadpool, thermal policy and `armv8.2-a+dotprod+fp16` build flags before duplicating them.
- Model availability: verify official 1B/400M/150M releases directly; community 1B checkpoints above are verified candidates, not evidence of official releases. Quoted 3x–7x speedups and device bandwidth/token-rate estimates require measurement.
- Backends: test Vulkan/KleidiAI first if supported by the bundled GGML revision; separately establish Adreno OpenCL/QNN and MediaTek SDK availability. Do not assume vendor libraries become usable merely by adding manifest tags. Keep a compatible CPU fallback and avoid unconditional i8mm instructions.
- Scheduling: discover actual CPU topology and permitted affinity masks; benchmark affinity and ADPF using native worker IDs and measured work durations. Avoid hardcoded core indices and unbounded high-priority compute threads that could starve UI/audio.
- Lifecycle/memory: evaluate service-owned inference and bounded, cancellation-safe wake locks. `largeHeap`, foreground services and mmap do not guarantee protection from LMK, thermal throttling or memory pressure; measure native as well as managed allocations.
- Streaming: prototype full-sentence token streaming, bounded token/PCM buffers, decoder scheduling and backpressure. Validate SNAC's receptive field before choosing overlap windows; measure clicks and context truncation. Prefix KV reuse must preserve exact prompt/token semantics in this custom runtime.
- Compression: construct licensed TTS prompt/audio-token calibration; compare IQ4/IQ3/K-quants, mixed embedding precision and supported Q8 KV-cache paths with objective and listening tests. Audio tokens also use input embeddings during autoregressive decoding; these are not prefill-only reads.
- Pruning: keep output-head slicing distinct from input vocabulary removal and preserve special-token mappings/tied-weight semantics. Width or layer pruning is experimental; validate compatibility and quality before publishing. No guaranteed lossless pruning, zero audible quantization loss or fixed-time QLoRA recovery.
- Keep Media3 playback unless measured benefits justify an Oboe/AudioTrack migration; verify background playback, notification controls and interruption behavior after any pipeline change.
    - 1 Verify and convert a smaller checkpoint - ToDo
        - Verify source provenance, tokenizer special IDs and speaker prompts against the native engine. Isolate converter dependencies, convert the selected pinned checkpoint to GGUF, then quantize with quality-appropriate calibration. Record tool versions, hashes and sizes; never commit weights.
        - Dependencies: See D1, D2 and D3.
        - Technology and module changes: New development-only model preparation tooling and quantized model artifact, pending validation.
        - Definition of done:
            - [ ] Native engine loads the smaller model and produces intelligible speech with correct SNAC tokens.
    - 2 Measure quality and mobile performance - ToDo
        - Compare representative PT-BR/EN sentences, speaker behavior, first-audio latency, memory and real-time factor with current Q2_K/Q3_K_M. Test cancellation and thermal behavior on the target phone; retain honest quality limitations.
        - Dependencies: Sub-task 1; existing benchmark UI and Android device.
        - Technology and module changes: None unless compatibility tests demonstrate a necessary native change.
        - Definition of done:
            - [ ] Measured results justify the selected lighter package; unsupported languages are clearly identified.
    - 3 Host verified artifacts and integrate downloads - ToDo
        - Resolve Cloudflare bucket/domain and access, verify redistribution terms, upload the approved GGUF and SNAC artifacts, and test HTTPS Range/resume and SHA-256. Add exact catalog metadata and an intentional fallback policy; update README/TECH_STACK and module docs if responsibilities change. Run VALIDATION, capture adb screenshots, append history and hand off InDevReview.
        - Dependencies: Sub-tasks 1–2; configured Cloudflare account and approved delivery location.
        - Technology and module changes: Cloudflare-hosted model package; no fabricated HF fallback URL.
        - Definition of done:
            - [ ] App downloads and runs the verified 1B package, required checks pass and documentation is updated.

The user-linked [chatboo AWQ](https://huggingface.co/chatboo/orpheus-3b-0.1-awq-4bit) remains a 3B pretrained model in Safetensors/AutoAWQ format, incompatible with the existing GGUF loader. The optional 3B Q2_K package is handled in [the reader task](memories_reader_task_state.md).
