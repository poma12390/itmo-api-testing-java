import json
import os
import sys
from collections import Counter
from pathlib import Path
from xml.etree import ElementTree


def stage_suite(name, reports, output):
    counts = Counter()
    for index, report in enumerate(sorted(reports)):
        tree = ElementTree.parse(report)
        for suite in tree.iter("testsuite"):
            suite.set("name", name)
        for case in tree.iter("testcase"):
            case.set("classname", f"{name} / {case.attrib['classname']}")
            status = next(
                (tag for tag in ("failure", "error", "skipped") if case.find(tag) is not None),
                "passed",
            )
            counts[status] += 1
        tree.write(output / f"{name}-{index}.xml", encoding="utf-8", xml_declaration=True)
    return counts


def coverage(report):
    if not report.is_file():
        return "no data"
    lines = ElementTree.parse(report).find("counter[@type='LINE']")
    if lines is None:
        return "no data"
    covered = int(lines.attrib["covered"])
    total = covered + int(lines.attrib["missed"])
    return f"{covered}/{total} ({covered / total:.2%})"


def main(artifacts, output):
    output.mkdir(parents=True, exist_ok=True)
    suites = {}
    environment = {}
    for java in (21, 25):
        report_dir = artifacts / f"test-reports-java-{java}"
        suites[f"API (Java {java})"] = report_dir.glob("surefire-reports/TEST-*.xml")
        suites[f"Web (Java {java})"] = report_dir.glob("failsafe-reports/TEST-*.xml")
        lines = coverage(report_dir / "site/jacoco/jacoco.xml")
        environment[f"JaCoCo lines (Java {java})"] = lines
    android = artifacts / "test-reports-android-35/mobile/android/build/outputs/androidTest-results"
    suites["Mobile (Android 35)"] = android.glob("connected/**/TEST-*.xml")

    print("### Line coverage\n")
    for name, value in environment.items():
        print(f"- {name} — {value}")

    print("\n### Test results\n")
    print("| Suite | Passed | Failed | Errors | Skipped | Pass rate |")
    print("| --- | ---: | ---: | ---: | ---: | ---: |")
    for name, reports in suites.items():
        counts = stage_suite(name, reports, output)
        passed, failed, errors, skipped = (counts[key] for key in ("passed", "failure", "error", "skipped"))
        executed = passed + failed + errors
        rate = f"{passed / executed:.2%}" if executed else "—"
        if counts:
            print(f"| {name} | {passed} | {failed} | {errors} | {skipped} | {rate} |")
        else:
            print(f"| {name} | — | — | — | — | No JUnit results |")
            environment[name] = "No JUnit results"
    with (output / "environment.properties").open("w", encoding="utf-8") as properties:
        for name, value in environment.items():
            escaped_name = name.replace(" ", "\\ ")
            properties.write(f"{escaped_name}={value}\n")

    run_number = int(os.getenv("GITHUB_RUN_NUMBER", "1"))
    attempt = int(os.getenv("GITHUB_RUN_ATTEMPT", "1"))
    executor = {
        "name": "GitHub Actions" if "GITHUB_RUN_ID" in os.environ else "Local run",
        "type": "github",
        "buildOrder": run_number * 1000 + attempt,
        "reportName": f"Run #{run_number}.{attempt}",
    }
    if "GITHUB_RUN_ID" in os.environ:
        executor["buildUrl"] = f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}/attempts/{attempt}"
    (output / "executor.json").write_text(json.dumps(executor), encoding="utf-8")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
