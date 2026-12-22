#include "kernel_scan.h"
#include <algorithm>
#include <array>
#include <cstdio>
#include <cstring>
#include <span>
#include <string>
#include <unistd.h>
#include <vector>

namespace tcqt::recall {
namespace {
template<typename T> T read(const void *address) {
    T value;
    std::memcpy(&value, address, sizeof(value));
    return value;
}

bool mapped(const dl_phdr_info &info, uintptr_t address, size_t size, uint32_t flags) {
    for (size_t i = 0; i < info.dlpi_phnum; ++i) {
        const auto &ph = info.dlpi_phdr[i];
        if (ph.p_type != PT_LOAD || (ph.p_flags & flags) != flags) continue;
        const uintptr_t start = info.dlpi_addr + ph.p_vaddr;
        if (address >= start && address - start <= ph.p_memsz &&
            size <= ph.p_memsz - (address - start)) return true;
    }
    return false;
}

int64_t signed_bits(uint32_t value, unsigned bits) {
    return int64_t(value ^ (uint32_t(1) << (bits - 1))) - (int64_t(1) << (bits - 1));
}
bool is_call(uint32_t word) { return (word & 0xfc000000) == 0x94000000; }
uintptr_t call_target(uintptr_t pc, uint32_t word) {
    return pc + signed_bits(word & 0x03ffffff, 26) * 4;
}

bool matches_site_load(const dl_phdr_info &info, size_t site, uintptr_t pc, uint32_t previous) {
    constexpr uint32_t loads[kSites] = {0xf8420ea8, 0xf9400028, 0xf9400028};
    if (previous == loads[site]) return true;
    if (site != 2 || !is_call(previous)) return false;
    // QQ 9.2.20 outlines the canary save and LDR X8,[X1] before the traceless CBZ.
    constexpr uint32_t helper[] = {0xd53bd057, 0xf94016e8, 0xf81f03a8, 0xf9400028, 0xd65f03c0};
    const uintptr_t target = call_target(pc - 4, previous);
    return mapped(info, target, sizeof(helper), PF_R | PF_X) &&
           std::memcmp(reinterpret_cast<const void *>(target), helper, sizeof(helper)) == 0;
}

bool is_end(uint32_t word) {
    return (word & 0xfffffc1f) == 0xd65f0000 || // RET
           (word & 0xfffffc1f) == 0xd61f0000 || // BR
           (word & 0xfc000000) == 0x14000000;   // B (outlined tail)
}

struct Function {
    uintptr_t start{};
    std::span<const uint32_t> code;
    explicit operator bool() const { return !code.empty(); }
};

struct Image {
    const dl_phdr_info &info;
    std::vector<uintptr_t> starts;

    bool initialize() {
        for (size_t i = 0; i < info.dlpi_phnum; ++i) {
            const auto &ph = info.dlpi_phdr[i];
            if (ph.p_type != PT_GNU_EH_FRAME) continue;
            const uintptr_t header = info.dlpi_addr + ph.p_vaddr;
            if (ph.p_memsz < 12 || !mapped(info, header, ph.p_memsz, PF_R)) return false;
            const auto p = reinterpret_cast<const uint8_t *>(header);
            // version=1, eh_frame=pcrel/sdata4, count=udata4, table=datarel/sdata4.
            if (read<uint32_t>(p) != 0x3b031b01) return false;
            const size_t count = read<uint32_t>(p + 8);
            if (count < 2 || count > (ph.p_memsz - 12) / 8) return false;
            starts.reserve(count);
            for (size_t j = 0; j < count; ++j) {
                const uintptr_t start = header + read<int32_t>(p + 12 + j * 8);
                if ((start & 3) != 0 || !mapped(info, start, 4, PF_R | PF_X) ||
                    (!starts.empty() && start <= starts.back())) return false;
                starts.push_back(start);
            }
            return true;
        }
        return false;
    }

    Function function(uintptr_t address) const {
        auto it = std::upper_bound(starts.begin(), starts.end(), address);
        if (it == starts.begin() || it == starts.end()) return {};
        const uintptr_t start = *(it - 1), end = *it;
        if (end - start > 65536 || !mapped(info, start, end - start, PF_R | PF_X)) return {};
        return {start, {reinterpret_cast<const uint32_t *>(start), (end - start) / 4}};
    }

    std::span<const uint32_t> instructions(uintptr_t address, size_t limit) const {
        const auto f = function(address);
        if (!f || (address & 3)) return {};
        const auto tail = f.code.subspan((address - f.start) / 4);
        return tail.first(std::min(limit, tail.size()));
    }
};

constexpr std::array<const char *, 6> kAnchors = {
    "HandleRecallNotifyInAndrSilence", "ReplaceToRecallMsg",
    "ReplaceToTracelessRecallMsgByNotify", "HandleRecallMsgNotify",
    "OnRecallMsgNotifyWithLocalRecord",
    "[Msg] on grp recall nfy ! frm:{} to:{}, pr:{} seq:{} rd:{} t:{} op_uid:{} op_t:{} is_off:{} trl_flag:{} is_andr_silence:{}"
};

bool locate_functions(const Image &image, std::array<Function, kAnchors.size()> &functions,
                      bool &legacy) {
    std::array<std::vector<uintptr_t>, kAnchors.size()> strings;
    auto collect = [&](size_t index, const char *anchor) {
        const size_t size = std::strlen(anchor) + 1;
        for (size_t i = 0; i < image.info.dlpi_phnum; ++i) {
            const auto &ph = image.info.dlpi_phdr[i];
            if (ph.p_type != PT_LOAD || !(ph.p_flags & PF_R)) continue;
            if (size > ph.p_filesz) continue;
            const auto begin = reinterpret_cast<const char *>(image.info.dlpi_addr + ph.p_vaddr);
            const char *p = begin, *end = begin + ph.p_filesz - size + 1;
            while (p < end) {
                p = static_cast<const char *>(std::memchr(p, anchor[0], end - p));
                if (p == nullptr) break;
                if ((p == begin || p[-1] == 0) && std::memcmp(p, anchor, size) == 0)
                    strings[index].push_back(reinterpret_cast<uintptr_t>(p));
                ++p;
            }
        }
    };
    for (size_t a = 0; a < kAnchors.size(); ++a) collect(a, kAnchors[a]);
    // 9.2.5–9.2.15 have neither Android silence log. Match the older pair together.
    legacy = strings.front().empty() && strings.back().empty();
    if (legacy) {
        collect(0, "HandleOfflineRecallMsgNotify");
        collect(strings.size() - 1,
                "[Msg] on grp recall nfy ! frm:{} to:{}, pr:{} seq:{} rd:{} t:{} op_uid:{} op_t:{} is_off:{} trl_flag:{}");
    }
    for (const auto &s : strings) if (s.empty()) return false;
    for (size_t i = 0; i < image.info.dlpi_phnum; ++i) {
        const auto &ph = image.info.dlpi_phdr[i];
        if (ph.p_type != PT_LOAD || (ph.p_flags & (PF_R | PF_X)) != (PF_R | PF_X)) continue;
        if (ph.p_vaddr & 3) return false;
        const auto words = reinterpret_cast<const uint32_t *>(image.info.dlpi_addr + ph.p_vaddr);
        const size_t count = ph.p_filesz / 4;
        for (size_t j = 0; j < count; ++j) {
            const uint32_t w = words[j];
            if ((w & 0x9f000000) != 0x90000000) continue; // ADRP
            const uintptr_t pc = reinterpret_cast<uintptr_t>(words + j);
            const uint32_t imm = ((w >> 5) & 0x7ffff) * 4 + ((w >> 29) & 3);
            const uintptr_t page = (pc & ~uintptr_t(4095)) + signed_bits(imm, 21) * 4096;
            for (size_t a = 0; a < strings.size(); ++a) for (const auto string : strings[a]) {
                if (page != (string & ~uintptr_t(4095))) continue;
                for (size_t k = j + 1; k < std::min(j + 17, count); ++k) {
                    const uint32_t add = words[k];
                    if ((add & 0xffc00000) != 0x91000000 || ((add >> 5) & 31) != (w & 31) ||
                        ((add >> 10) & 4095) != (string & 4095)) continue;
                    const auto f = image.function(pc);
                    if (!f || (functions[a] && functions[a].start != f.start)) return false;
                    functions[a] = f; // Multiple log references in one function are expected.
                }
            }
        }
    }
    for (const auto &f : functions) if (!f) return false;
    return true;
}

bool has(std::span<const uint32_t> code, uint32_t word) {
    return std::find(code.begin(), code.end(), word) != code.end();
}

bool verify_worker(const Image &image, const Function &worker, bool legacy,
                   uintptr_t &query, const char *&error) {
    error = "missing or ambiguous account parameter 5003";
    size_t qi = worker.code.size();
    for (size_t i = 0; i < worker.code.size(); ++i) if (worker.code[i] == 0x52827168) {
        if (qi != worker.code.size()) return false;
        qi = i; // MOV W8,#5003
    }
    if (qi == worker.code.size()) return false;
    error = "unsupported normalized notify construction";
    // Normalized RecallNotify construction: peer at base, sender +48,
    // recipient +60, operator +80, seq +20, extra +a8; session is manager+8.
    // 9.3.95 moves the object from SP+1a8 to SP+1b8, hoists W22=1 and
    // inlines three zero stores. Locate the constructor instead of counting
    // backwards a fixed 24 instructions from the account query.
    const size_t window_begin = qi > 32 ? qi - 32 : 0;
    const size_t sender = legacy ? 5 : 1;
    size_t begin = qi;
    for (size_t i = window_begin; i + sender + 1 < qi; ++i) {
        if ((worker.code[i] & 0xffc003ff) != 0x910003e8 ||
            worker.code[i + sender] != 0x9101210a || worker.code[i + sender + 1] != 0x91018109) continue;
        if (begin != qi) return false;
        begin = i;
    }
    // The offline worker keeps chat/manager/operator in W24/X22/X27 and
    // schedules four instructions that preserve X8 before computing sender.
    const uint32_t chat = legacy ? 24 : 22;
    const uint32_t manager = legacy ? 22 : 21;
    const uint32_t op = legacy ? 27 : 24;
    const uint32_t init_chat = 0x52800020 | chat; // MOV Wn,#1
    if (begin == qi || !has(worker.code.subspan(window_begin, qi - window_begin), init_chat)) return false;
    if (legacy && (worker.code[begin + 1] != 0x12000009 ||
                   (worker.code[begin + 2] & 0xffc003ff) != 0x910003fa ||
                   (worker.code[begin + 3] & 0xffc003ff) != 0xb90003e9 ||
                   (worker.code[begin + 4] & 0x9f00001f) != 0x90000019)) return false;
    const unsigned notify_stack = (worker.code[begin] >> 10) & 4095;
    // Mask only SP-relative allocation/spill locations, not object field offsets
    // or registers. The sequence pointer must be reloaded from its own spill.
    const uint32_t construction[][2] = {
        {0xa9002be9, 0xffc07fff}, {0x91020100 | op, 0xffffffff}, {0x91008109, 0xffffffff},
        {0x9102a108, 0xffffffff}, {0xf90003e9, 0xffc003ff}, {0xf90003e8, 0xffc003ff},
        {0xf90003e0 | manager, 0xffc003ff}, {0xf90003e0 | op, 0xffc003ff}, {0xf94003e8, 0xffc003ff},
        {0x6f00e400, 0xffffffff}, {0x91002000 | (manager << 5), 0xffffffff}
    };
    std::vector<uint32_t> setup;
    for (size_t i = begin + sender + 2; i < qi; ++i) {
        const auto w = worker.code[i];
        if (is_call(w) || (w & 0x9f000000) == 0x90000000 || w == init_chat) continue;
        if (legacy) {
            if ((w & 0xffc003ff) == 0x91000339 || w == 0x91050357) continue; // X25 literal, X26+0x140
        } else if ((w & 0xffc003ff) == 0x910002f7 || (w & 0xffc003ff) == 0x910003f9) continue;
        setup.push_back(w);
    }
    if (setup.size() < std::size(construction)) return false;
    for (size_t i = 0; i < std::size(construction); ++i)
        if ((setup[i] & construction[i][1]) != construction[i][0]) return false;
    if ((setup[4] & 0x003ffc00) != (setup[8] & 0x003ffc00)) return false;
    // These stores tie the chat/operator fields to that same stack object.
    if ((notify_stack & 7) || notify_stack + 0x18 > 4095 ||
        !has(worker.code, 0x390003e0 | chat | ((notify_stack + 0x18) << 10)) ||
        !has(worker.code, 0xb90003ff | (((notify_stack + 0x78) / 4) << 10))) return false;
    error = "unsupported native session query arguments";
    size_t call = qi + 1;
    while (call < std::min(qi + 13, worker.code.size()) && !is_call(worker.code[call])) ++call;
    if (call == std::min(qi + 13, worker.code.size())) return false;
    const auto args = worker.code.subspan(qi + 1, call - qi - 1);
    if (!has(args, 0x52800202) || !has(args, 0x52800023)) return false; // W2=0x10,W3=1
    query = call_target(worker.start + call * 4, worker.code[call]);
    const auto qf = image.function(query);
    if (!qf || qf.start != query) return false;
    std::vector<uint32_t> query_code(qf.code.begin(), qf.code.end());
    for (size_t i = 0; i < qf.code.size(); ++i) if (is_call(qf.code[i])) {
        const auto helper = image.instructions(call_target(query + i * 4, qf.code[i]), 32);
        for (const auto w : helper) {
            query_code.push_back(w);
            if (is_end(w)) break;
        }
    }
    for (const auto w : {0xaa0503f3u, 0xaa0403f4u, 0xaa0303f5u, 0xaa0203f6u})
        if (!has(query_code, w)) return false;
    error = "unsupported libc++ string view ABI";
    size_t view_call = qi;
    while (view_call != 0 && !is_call(worker.code[view_call - 1])) --view_call;
    if (view_call == 0) return false;
    const auto view = image.instructions(call_target(worker.start + (view_call - 1) * 4,
                                                     worker.code[view_call - 1]), 7);
    constexpr uint32_t string_view[] = {
        0x39400008, 0xa940a40a, 0x7200011f, 0xd341fd08, 0x9a801520, 0x9a8a0101, 0xd65f03c0
    };
    if (view.size() != std::size(string_view) ||
        !std::equal(std::begin(string_view), std::end(string_view), view.begin())) return false;
    error = "unsupported normalized notify scalar fields";
    // PB scalar getters followed by stores prove seq/client/random/server UID/time.
    const uint32_t setters[] = {0x52800281, 0x52800061, 0x528000c1, 0x52800081, 0x528000a1};
    const unsigned expected[] = {0x20, 0x28, 0x30, 0x38, 0x40};
    for (size_t field = 0; field < std::size(setters); ++field) {
        bool found = false;
        for (size_t i = qi + 1; i < worker.code.size(); ++i) if (worker.code[i] == setters[field]) {
            for (size_t j = i + 1; j < std::min(i + 9, worker.code.size()); ++j) {
                const auto w = worker.code[j];
                if ((w & 0xffc003e0) != 0xf90003e0 || ((w & 31) != 0 && (w & 31) != 8)) continue;
                found = ((w >> 10) & 4095) * 8 == notify_stack + expected[field];
                break;
            }
            if (found) break;
        }
        if (!found) return false;
    }
    return true;
}

bool verify_getters(const Image &image, const Function &replace, const Function &traceless) {
    unsigned slots = 0;
    auto inspect = [&](std::span<const uint32_t> code) {
        for (const auto w : code) {
            if ((w & 0xffc003e0) != 0xf9400100) continue; // LDR Xt,[X8,#vtable offset]
            const auto offset = ((w >> 10) & 4095) * 8;
            const unsigned wanted[] = {0, 8, 0x18, 0x40, 0xa0};
            for (size_t j = 0; j < std::size(wanted); ++j) if (offset == wanted[j]) slots |= 1 << j;
        }
    };
    for (const auto &f : {replace, traceless}) {
        inspect(f.code);
        for (size_t i = 0; i < f.code.size(); ++i) if (is_call(f.code[i])) {
            const uintptr_t target = call_target(f.start + i * 4, f.code[i]);
            const auto helper = image.instructions(target, 32);
            size_t size = 0;
            while (size < helper.size()) if (is_end(helper[size++])) break;
            inspect(helper.first(size));
        }
    }
    return slots == 31;
}

struct Cache {
    uint32_t revision{};
    char id[40]{};
    uintptr_t offsets[kSites]{};
    uint32_t instructions[kSites]{};
    uintptr_t query{};
    uint32_t query_instruction{};
    uint8_t session_register{}, site_mask{}, replace_handler{};
    uint32_t checksum{};
};
uint32_t checksum(const Cache &cache) {
    const auto p = reinterpret_cast<const unsigned char *>(&cache);
    uint32_t hash = 2166136261u;
    for (size_t i = 0; i < offsetof(Cache, checksum); ++i) hash = (hash ^ p[i]) * 16777619u;
    return hash;
}
} // namespace

bool read_kernel_build_id(const dl_phdr_info &info, char (&id)[41]) {
    id[0] = 0;
    for (size_t i = 0; i < info.dlpi_phnum; ++i) {
        const auto &ph = info.dlpi_phdr[i];
        if (ph.p_type != PT_NOTE) continue;
        auto p = reinterpret_cast<const uint8_t *>(info.dlpi_addr + ph.p_vaddr);
        auto end = p + ph.p_memsz;
        // Android's linker has validated the loaded program headers; note lengths
        // and cached RVAs remain external data, so validate those at this boundary.
        while (size_t(end - p) >= sizeof(Elf64_Nhdr)) {
            const auto note = read<Elf64_Nhdr>(p);
            p += sizeof(note);
            const size_t name = (size_t(note.n_namesz) + 3) & ~size_t(3);
            const size_t desc = (size_t(note.n_descsz) + 3) & ~size_t(3);
            if (name > size_t(end - p) || desc > size_t(end - p) - name) break;
            if (note.n_type == NT_GNU_BUILD_ID && note.n_namesz == 4 && note.n_descsz == 20 &&
                std::memcmp(p, "GNU", 4) == 0) {
                constexpr char hex[] = "0123456789abcdef";
                for (size_t j = 0; j < 20; ++j) {
                    id[j * 2] = hex[p[name + j] >> 4];
                    id[j * 2 + 1] = hex[p[name + j] & 15];
                }
                id[40] = 0;
                return true;
            }
            p += name + desc;
        }
    }
    return false;
}

bool scan_kernel(const dl_phdr_info &info, KernelProfile &result, const char *&error) {
    Image image{info, {}};
    error = "unsupported unwind table";
    if (!image.initialize()) return false;
    std::array<Function, kAnchors.size()> functions{};
    error = "missing or ambiguous recall log references";
    bool legacy{};
    if (!locate_functions(image, functions, legacy)) return false;
    KernelProfile profile{};
    profile.version = "auto";
    error = "unsupported recall branch/register convention";
    for (size_t site = 0; site < kSites; ++site) {
        const auto &f = functions[site];
        for (size_t i = 1; i < std::min(size_t(25), f.code.size()); ++i) {
            const auto w = f.code[i];
            const uintptr_t pc = f.start + i * 4;
            if ((w & 0xff00001f) != 0xb4000008 || !matches_site_load(info, site, pc, f.code[i - 1])) continue;
            const uintptr_t target = pc + signed_bits((w >> 5) & 0x7ffff, 19) * 4;
            if (profile.offsets[site] || target <= pc || target >= f.start + f.code.size() * 4) return false;
            profile.offsets[site] = pc - info.dlpi_addr;
            profile.instructions[site] = w;
        }
        if (!profile.offsets[site]) return false;
    }
    error = "unsupported notify/string/session layout";
    uintptr_t query{};
    if (!verify_worker(image, functions[3], legacy, query, error)) return false;
    error = "unsupported record getter layout";
    if (!verify_getters(image, functions[1], functions[2])) return false;
    profile.session_query = query - info.dlpi_addr;
    profile.query_instruction = read<uint32_t>(reinterpret_cast<const void *>(query));
    result = profile;
    error = nullptr;
    return true;
}

bool validate_kernel_targets(const dl_phdr_info &info, const KernelProfile &profile) {
    if (profile.site_mask == 0 || (profile.site_mask & ~uint8_t(0x07)) != 0 ||
        (profile.session_register != 0 && profile.session_register != 4) ||
        profile.replace_handler > 1 ||
        (profile.replace_handler == 1 && profile.site_mask != 0x02))
        return false;
    for (size_t i = 0; i < kSites; ++i) {
        if ((profile.site_mask & (1u << i)) == 0) {
            if (profile.offsets[i] != 0 || profile.instructions[i] != 0) return false;
            continue;
        }
        const uintptr_t offset = profile.offsets[i];
        if (offset < 4 || offset > UINTPTR_MAX - info.dlpi_addr || (offset & 3)) return false;
        const uintptr_t address = info.dlpi_addr + offset;
        if (!mapped(info, address - 4, 16, PF_R | PF_X)) return false;
        const auto p = reinterpret_cast<const uint32_t *>(address);
        if (p[0] != profile.instructions[i] || !matches_site_load(info, i, address, p[-1])) return false;
        if (i == 1 && p[2] != 0x2a0503f5) return false;
        if (i == 2 && p[1] != 0x39430449) return false;
    }
    if (profile.session_query > UINTPTR_MAX - info.dlpi_addr || (profile.session_query & 3)) return false;
    const uintptr_t query = info.dlpi_addr + profile.session_query;
    return mapped(info, query, 4, PF_R | PF_X) && profile.query_instruction == 0xd10243ff &&
           read<uint32_t>(reinterpret_cast<const void *>(query)) == profile.query_instruction;
}

bool read_kernel_cache(const char *path, const char *id, KernelProfile &profile) {
    auto file = std::fopen(path, "rb");
    if (file == nullptr) return false;
    Cache cache{};
    const bool complete = std::fread(&cache, sizeof(cache), 1, file) == 1 && std::fgetc(file) == EOF;
    std::fclose(file);
    if (!complete || cache.revision != kKernelScanRevision || std::memcmp(cache.id, id, 40) != 0 ||
        cache.checksum != checksum(cache)) return false;
    profile = {"cached", id, {}, {}, cache.query, cache.query_instruction};
    profile.session_register = cache.session_register;
    profile.site_mask = cache.site_mask;
    profile.replace_handler = cache.replace_handler;
    std::copy(std::begin(cache.offsets), std::end(cache.offsets), profile.offsets);
    std::copy(std::begin(cache.instructions), std::end(cache.instructions), profile.instructions);
    return true;
}

bool write_kernel_cache(const char *path, const char *id, const KernelProfile &profile) {
    Cache cache{};
    cache.revision = kKernelScanRevision;
    std::memcpy(cache.id, id, 40);
    std::copy(std::begin(profile.offsets), std::end(profile.offsets), cache.offsets);
    std::copy(std::begin(profile.instructions), std::end(profile.instructions), cache.instructions);
    cache.query = profile.session_query;
    cache.query_instruction = profile.query_instruction;
    cache.session_register = profile.session_register;
    cache.site_mask = profile.site_mask;
    cache.replace_handler = profile.replace_handler;
    cache.checksum = checksum(cache);
    const std::string temporary = std::string(path) + "." + std::to_string(getpid()) + ".tmp";
    auto file = std::fopen(temporary.c_str(), "wb");
    if (file == nullptr) return false;
    bool ok = std::fwrite(&cache, sizeof(cache), 1, file) == 1;
    if (std::fclose(file) != 0) ok = false;
    if (ok) ok = std::rename(temporary.c_str(), path) == 0;
    if (!ok) std::remove(temporary.c_str());
    return ok;
}
} // namespace tcqt::recall
