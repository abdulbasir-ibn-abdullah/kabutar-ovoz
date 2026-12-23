// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
//
// Replaces libpiper's japanese_phonemizer.cpp, which needs OpenJTalk and a 107 MB dictionary. piper.cpp only touches
// this class for voices with phoneme_type "japanese"; load() returning false makes piper_create() fail for them.
#include "japanese_phonemizer.h"

namespace piper {

JapanesePhonemizer::JapanesePhonemizer() = default;
JapanesePhonemizer::~JapanesePhonemizer() = default;

bool JapanesePhonemizer::load(const std::string & /*openjtalk_dict_dir*/) { return false; }

std::vector<std::string> JapanesePhonemizer::phonemize(const std::string & /*text*/) { return {}; }

} // namespace piper
