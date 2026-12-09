#!/usr/bin/env python3
"""Normalize the Dynadot API command contract (JSON) into a stable baseline.

Dynadot serves the per-command contract from a JSON endpoint consumed by the
documentation SPA. The response wraps the contract in ``data.data`` and the
response demos embed live epoch timestamps, so a raw fetch differs on every
run. This script extracts the contract and masks only the volatile values so
the diff fires on real schema changes.

Usage: normalize-dynadot-contract.py <raw.json> <out.normalized>
"""
import json
import re
import sys

# 13-digit epoch millisecond values appear inside response demos.
EPOCH_MS = re.compile(r"\b\d{13}\b")
# The demo serializer emits the XML declaration with and without
# standalone="no", and sometimes omits the newline that follows it.
XML_DECL = re.compile(r"^<\?xml[^?]*\?>\s*")


def normalize_text(text):
    text = EPOCH_MS.sub("0", text)
    text = XML_DECL.sub('<?xml version="1.0" encoding="UTF-8"?>\n', text)
    return text.rstrip() if text.lstrip().startswith("<?xml") else text


def normalize(value):
    if isinstance(value, dict):
        return {key: normalize(item) for key, item in value.items()}
    if isinstance(value, list):
        return [normalize(item) for item in value]
    if isinstance(value, str):
        return normalize_text(value)
    return value


def extract_contract(document):
    """Return the contract object, unwrapping the endpoint envelope when present."""
    if not isinstance(document, dict):
        raise ValueError("payload is not a JSON object")
    if "commonCommand" in document:
        return document
    data = document.get("data")
    if isinstance(data, dict):
        nested = data.get("data")
        if isinstance(nested, dict) and "commonCommand" in nested:
            return nested
        if "commonCommand" in data:
            return data
    raise ValueError("payload does not contain a command contract")


def main():
    if len(sys.argv) != 3:
        print(f"Usage: {sys.argv[0]} <raw.json> <out.normalized>", file=sys.stderr)
        sys.exit(2)

    raw_path, out_path = sys.argv[1], sys.argv[2]
    with open(raw_path, encoding="utf-8", errors="replace") as handle:
        document = json.load(handle)

    contract = extract_contract(document)
    normalized = normalize(contract)

    with open(out_path, "w", encoding="utf-8", newline="\n") as handle:
        json.dump(normalized, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write("\n")


if __name__ == "__main__":
    main()
