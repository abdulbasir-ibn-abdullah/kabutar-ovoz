// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
// Ovoz paketi -> chaqiruvchi (Kabutar) jonli hodisalar. Kabutar bu interfeysni AIDL generatorisiz, qo'lda
// (Binder.onTransact) amalga oshiradi: deskriptor "uz.oqkabutar.speech.ISpeechCallback", onEvent —
// FIRST_CALL_TRANSACTION, FLAG_ONEWAY, Parcel: interfeys tokeni + String (JSON). Tartib o'zgarmaydi.
package uz.oqkabutar.speech;

interface ISpeechCallback {
    // 1 (FIRST_CALL_TRANSACTION + 0)
    oneway void onEvent(String json);
}
