"""Convert NIST ACVP public signature-verification fixtures into input for PqTest."""
import json
import pathlib
import sys
folder = pathlib.Path(sys.argv[1])
prompt = json.loads((folder / "prompt.json").read_text(encoding="utf-8"))
results = json.loads((folder / "expectedResults.json").read_text(encoding="utf-8"))
expected = {case["tcId"]:case["testPassed"] for group in results["testGroups"] for case in group["tests"]}
with (folder / "nist.txt").open("w", encoding="ascii") as out:
    for group in prompt["testGroups"]:
        if (group["parameterSet"], group.get("signatureInterface"), group.get("preHash")) == ("ML-DSA-65", "external", "pure"):
            for t in group["tests"]:
                print(t["tcId"], t["pk"], t["message"], t["context"], t["signature"], expected[t["tcId"]], sep="|", file=out)
