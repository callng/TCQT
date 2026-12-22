// Runs the production resolver on unmodified, mapped ARM64 ELF files. No QQ hooks.
#include "../../app/src/main/cpp/recall/kernel_scan.h"
#include <algorithm>
#include <chrono>
#include <cstdlib>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <string>
#include <unistd.h>

int main(int argc, char **argv) {
    if (argc != 2 && argc != 3) return 2;
    const bool profile_mode = argc == 3 && std::strcmp(argv[2], "--profile") == 0;
    const int fd = open(argv[1], O_RDONLY);
    struct stat st{};
    if (fd < 0 || fstat(fd, &st) != 0) return 3;
    const auto file = static_cast<const unsigned char *>(mmap(nullptr, st.st_size, PROT_READ, MAP_PRIVATE, fd, 0));
    close(fd);
    if (file == MAP_FAILED) return 3;
    const auto eh = reinterpret_cast<const Elf64_Ehdr *>(file);
    if (std::memcmp(eh->e_ident, ELFMAG, SELFMAG) || eh->e_machine != EM_AARCH64) return 4;
    const auto ph = reinterpret_cast<const Elf64_Phdr *>(file + eh->e_phoff);
    size_t size = 0;
    for (size_t i = 0; i < eh->e_phnum; ++i)
        if (ph[i].p_type == PT_LOAD) size = std::max(size, size_t(ph[i].p_vaddr + ph[i].p_memsz));
    const auto image = static_cast<unsigned char *>(mmap(nullptr, size, PROT_READ | PROT_WRITE,
                                                        MAP_PRIVATE | MAP_ANONYMOUS, -1, 0));
    if (image == MAP_FAILED) return 3;
    for (size_t i = 0; i < eh->e_phnum; ++i)
        if (ph[i].p_type == PT_LOAD) std::memcpy(image + ph[i].p_vaddr, file + ph[i].p_offset, ph[i].p_filesz);
    dl_phdr_info info{};
    info.dlpi_addr = reinterpret_cast<uintptr_t>(image);
    info.dlpi_phdr = ph;
    info.dlpi_phnum = eh->e_phnum;
    const auto start = std::chrono::steady_clock::now();
    tcqt::recall::KernelProfile profile{};
    const char *error{};
    bool ok{};
    if (profile_mode) {
        char id[41]{};
        ok = tcqt::recall::read_kernel_build_id(info, id);
        if (ok) for (const auto &candidate : tcqt::recall::KERNEL_PROFILES) {
            if (std::strcmp(id, candidate.build_id) == 0) {
                profile = candidate;
                break;
            }
        }
        ok = ok && profile.build_id != nullptr &&
            tcqt::recall::validate_kernel_targets(info, profile);
    } else {
        ok = tcqt::recall::scan_kernel(info, profile, error) &&
             tcqt::recall::validate_kernel_targets(info, profile);
    }
    const auto us = std::chrono::duration_cast<std::chrono::microseconds>(
        std::chrono::steady_clock::now() - start).count();
    if (ok && profile_mode)
        std::printf("PROFILE %s mask=%x session_register=%u handler=%u\n",
                    profile.version, profile.site_mask, profile.session_register, profile.replace_handler);
    else if (ok) std::printf("%zx %zx %zx %x %x %x %zx %x %lld\n", profile.offsets[0],
        profile.offsets[1], profile.offsets[2], profile.instructions[0], profile.instructions[1],
        profile.instructions[2], profile.session_query, profile.query_instruction, static_cast<long long>(us));
    else std::printf("FAIL %s\n", error ? error : "target validation");
    int failures = ok ? 0 : 1;
    if (ok && argc == 3 && std::strcmp(argv[2], "--checks") == 0) {
        using namespace tcqt::recall;
        auto test = [&](const char *name, bool condition) {
            std::printf("%s %s\n", condition ? "PASS" : "FAIL", name);
            if (!condition) ++failures;
        };
        auto resolve = [&] {
            KernelProfile output{};
            return scan_kernel(info, output, error) && validate_kernel_targets(info, output);
        };
        char id[41]{};
        test("loaded ELF Build ID readable", read_kernel_build_id(info, id));
        test("empty hook mask rejected", [&] { auto invalid = profile; invalid.site_mask = 0; return !validate_kernel_targets(info, invalid); }());
        auto word = reinterpret_cast<uint32_t *>(image + profile.offsets[1] + 8);
        const auto saved = *word;
        *word = 0x2a0403f5; // MOV W21,W4, incompatible by_notify parameter.
        test("changed W5 convention rejected", !resolve());
        *word = saved;
        auto load = reinterpret_cast<uint32_t *>(image + profile.offsets[2] - 4);
        if ((*load & 0xfc000000) == 0x94000000) {
            // 9.2.20 loads the record in the fourth instruction of the BL target.
            const int32_t displacement = static_cast<int32_t>(*load << 6) >> 6;
            auto record_load = load + displacement + 3;
            const auto original = *record_load;
            test("outlined record load fixture found", original == 0xf9400028);
            *record_load = 0xf9400048; // LDR X8,[X2]
            test("changed outlined load rejected by scanner", !resolve());
            test("changed outlined load rejected by profile", !validate_kernel_targets(info, profile));
            *record_load = original;
        }
        const auto words = reinterpret_cast<uint32_t *>(image);
        const auto end = words + size / 4;
        uint32_t *layout = end, *query = end;
        for (auto p = words; p + 32 < end; ++p) {
            if ((*p & 0xffc003ff) != 0x910003e8) continue;
            const size_t sender = p[1] == 0x12000009 ? 5 : 1;
            if (p[sender] != 0x9101210a || p[sender + 1] != 0x91018109) continue;
            auto q = std::find(p + sender + 2, p + 32, 0x52827168);
            if (q == p + 32) continue;
            layout = p;
            query = q;
            break;
        }
        test("notify constructor fixture found", layout != end);
        if (layout != end) {
            const auto base = (*layout >> 10) & 4095;
            const bool legacy = layout[1] == 0x12000009;
            if (legacy) {
                layout[1] = 0x12000008; // AND W8,W0,#1 destroys the notify base.
                test("clobbered offline notify base rejected", !resolve());
                layout[1] = 0x12000009;
            }
            const uint32_t fields[] = {0x9101210a, 0x91018109, legacy ? 0x9102011bu : 0x91020118u,
                                       0x91008109, 0x9102a108, legacy ? 0x910022c0u : 0x910022a0u};
            const char *names[] = {"changed sender layout rejected", "changed recipient layout rejected",
                                   "changed operator layout rejected", "changed sequence pointer rejected",
                                   "changed extra layout rejected", "changed session layout rejected"};
            for (size_t i = 0; i < std::size(fields); ++i) {
                auto field = std::find(layout, query, fields[i]);
                test("constructor field fixture found", field != query);
                if (field == query) continue;
                *field += 0x4000; // ADD immediate +0x10, retaining its registers.
                test(names[i], !resolve());
                *field = fields[i];
            }
            const auto original_base = *layout;
            *layout += 0x4000; // Object moved, but its scalar stores did not move.
            test("inconsistent notify base rejected", !resolve());
            *layout = original_base;
            const uint32_t stores[] = {
                (legacy ? 0x390003f8 : 0x390003f6) | ((base + 0x18) << 10),
                0xb90003ff | (((base + 0x78) / 4) << 10),
                0xf90003e0 | (((base + 0x20) / 8) << 10)
            };
            const char *store_names[] = {"changed chat type layout rejected",
                                         "changed operator type layout rejected",
                                         "changed sequence scalar layout rejected"};
            auto worker_end = std::min(query + 512, end);
            for (size_t i = 0; i < std::size(stores); ++i) {
                auto store = std::find(query, worker_end, stores[i]);
                test("notify store fixture found", store != worker_end);
                if (store == worker_end) continue;
                *store += 0x400; // Change only the encoded destination offset.
                test(store_names[i], !resolve());
                *store = stores[i];
            }
            auto reload = std::find_if(layout, query, [](uint32_t w) {
                return (w & 0xffc003ff) == 0xf94003e8;
            });
            test("sequence reload fixture found", reload != query);
            if (reload != query) {
                const auto original = *reload;
                *reload += 0x400;
                test("mismatched sequence spill rejected", !resolve());
                *reload = original;
            }
        }
        const char anchor[] = "ReplaceToRecallMsg";
        auto text = std::search(image, image + size, std::begin(anchor), std::end(anchor));
        test("recall name fixture found", text != image + size);
        if (text != image + size) {
            *text = '_';
            test("missing recall name rejected", !resolve());
            *text = 'R';
            // Add a reference in the unrelated session-query function. Candidates
            // must be unique functions, not merely the first string xref found.
            auto code = reinterpret_cast<uint32_t *>(image + profile.session_query);
            const uint32_t original[] = {code[0], code[1]};
            const auto delta = (int64_t(reinterpret_cast<uintptr_t>(text) & ~uintptr_t(4095)) -
                                int64_t(reinterpret_cast<uintptr_t>(code) & ~uintptr_t(4095))) / 4096;
            const auto imm = uint32_t(delta) & 0x1fffff;
            code[0] = 0x90000000 | ((imm & 3) << 29) | ((imm >> 2) << 5);
            code[1] = 0x91000000 | ((reinterpret_cast<uintptr_t>(text) & 4095) << 10);
            test("ambiguous function references rejected", !resolve() && error &&
                 std::strstr(error, "ambiguous") != nullptr);
            std::copy(std::begin(original), std::end(original), code);
        }
        for (size_t i = 0; i < info.dlpi_phnum; ++i) if (ph[i].p_type == PT_GNU_EH_FRAME) {
            auto count = reinterpret_cast<uint32_t *>(image + ph[i].p_vaddr + 8);
            const auto original = *count;
            *count = 0xffffffff;
            test("out-of-bounds unwind table rejected", !resolve());
            *count = original;
        }
        auto invalid = profile;
        invalid.offsets[0] = UINTPTR_MAX - 3;
        test("out-of-bounds cached RVA rejected", !validate_kernel_targets(info, invalid));
        test("restored kernel resolves", resolve());
        const char *directory = std::getenv("TMPDIR");
        std::string temporary = std::string(directory ? directory : "/tmp") + "/tcqt-kernel-cache-XXXXXX";
        const int cache_fd = mkstemp(temporary.data());
        test("cache fixture created", cache_fd >= 0);
        if (cache_fd >= 0) {
            close(cache_fd);
            KernelProfile cached{};
            test("native cache round trip", write_kernel_cache(temporary.c_str(), id, profile) &&
                read_kernel_cache(temporary.c_str(), id, cached) && validate_kernel_targets(info, cached) &&
                std::equal(std::begin(profile.offsets), std::end(profile.offsets), cached.offsets) &&
                profile.session_query == cached.session_query && profile.site_mask == cached.site_mask &&
                profile.session_register == cached.session_register &&
                profile.replace_handler == cached.replace_handler);
            char other_id[41];
            std::memset(other_id, '0', 40);
            other_id[40] = 0;
            test("other Build ID cache rejected", !read_kernel_cache(temporary.c_str(), other_id, cached));
            auto file = std::fopen(temporary.c_str(), "r+b");
            const uint32_t old_revision = kKernelScanRevision + 1;
            std::fwrite(&old_revision, sizeof(old_revision), 1, file);
            std::fclose(file);
            test("other scanner revision rejected", !read_kernel_cache(temporary.c_str(), id, cached));
            write_kernel_cache(temporary.c_str(), id, profile);
            file = std::fopen(temporary.c_str(), "r+b");
            std::fseek(file, 48, SEEK_SET);
            std::fputc(0xff, file);
            std::fclose(file);
            test("corrupt cached targets rejected", !read_kernel_cache(temporary.c_str(), id, cached));
            file = std::fopen(temporary.c_str(), "wb");
            std::fputc(0, file);
            std::fclose(file);
            test("truncated cache rejected", !read_kernel_cache(temporary.c_str(), id, cached));
            std::remove(temporary.c_str());
            test("unwritable cache path leaves resolver usable",
                !write_kernel_cache((temporary + "/missing").c_str(), id, profile) && resolve());
        }
    }
    munmap(image, size);
    munmap(const_cast<unsigned char *>(file), st.st_size);
    return failures == 0 ? 0 : 1;
}
