import { createFileRoute, useNavigate } from "@tanstack/react-router";
import { useState } from "react";
import { PageHeader, Panel } from "@/components/layout/app-shell";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { DEMO_MOTHER_ACCOUNT_ID, insert, useDB } from "@/lib/chdr/store";

export const Route = createFileRoute("/midwife/children/register")({ component: RegisterChild });

function RegisterChild() {
  const db = useDB();
  const navigate = useNavigate();
  const [form, setForm] = useState({
    regNo: "",
    name: "",
    sex: "F" as "M" | "F",
    dob: "",
    regDate: new Date().toISOString().slice(0, 10),
    motherName: "",
    motherAccountId: "",
    motherAge: "",
    address: "",
    birthHospital: "",
    moh: "",
    phmArea: "",
    phmId: "",
    birthWeightKg: "",
    birthLengthCm: "",
    bfFirstHour: "YES" as "YES" | "NO",
    hypothyroidScreened: "NO" as "YES" | "NO",
    hypothyroidResult: "",
    specialCareReasons: "",
    observations: "",
  });
  const [error, setError] = useState("");
  const set = (key: string, value: string) => setForm((p) => ({ ...p, [key]: value }));
  function submit(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    if (
      !form.regNo.trim() ||
      !form.name.trim() ||
      !form.dob ||
      !form.motherName.trim() ||
      !form.address.trim() ||
      !form.birthHospital.trim() ||
      !form.moh.trim() ||
      !form.phmArea.trim() ||
      !form.phmId.trim() ||
      !form.birthWeightKg ||
      !form.birthLengthCm
    ) {
      setError("Complete all required fields.");
      return;
    }
    if (db.children.some((c) => c.regNo === form.regNo)) {
      setError("Registration number already exists.");
      return;
    }
    const weight = Number(form.birthWeightKg),
      length = Number(form.birthLengthCm);
    if (
      !Number.isFinite(weight) ||
      weight < 0.5 ||
      weight > 8 ||
      !Number.isFinite(length) ||
      length < 20 ||
      length > 70
    ) {
      setError("Check birth weight and length values.");
      return;
    }
    const { motherAge, ...fields } = form;
    const child = insert("children", {
      ...fields,
      ...(motherAge.trim() && { motherAge: Number(motherAge) }),
      birthWeightKg: weight,
      birthLengthCm: length,
      specialCareReasons: form.specialCareReasons
        .split("\n")
        .map((x) => x.trim())
        .filter(Boolean),
    });
    void navigate({ to: "/midwife/children/$id", params: { id: child.id } });
  }
  const fields: [string, string, boolean?][] = [
    ["regNo", "Registration number", true],
    ["name", "Child's full name", true],
    ["dob", "Date of birth", true],
    ["regDate", "Registration date", true],
    ["motherName", "Mother's full name", true],
    ["motherAccountId", `Mother portal account ID (optional, demo: ${DEMO_MOTHER_ACCOUNT_ID})`],
    ["motherAge", "Mother's age"],
    ["address", "Residential address", true],
    ["birthHospital", "Birth hospital", true],
    ["moh", "MOH area", true],
    ["phmArea", "PHM area", true],
    ["phmId", "Assigned PHM ID / name", true],
    ["birthWeightKg", "Birth weight (kg)", true],
    ["birthLengthCm", "Birth length (cm)", true],
    ["hypothyroidResult", "Congenital hypothyroidism result"],
  ];
  return (
    <>
      <PageHeader
        title="Register child"
        subtitle="Create the birth record and start the 0–60 month follow-up timeline."
      />
      <Panel>
        <form onSubmit={submit} className="space-y-5">
          <div className="grid gap-4 md:grid-cols-2">
            {fields.map(([key, label, required]) => (
              <label key={key} className="space-y-1 text-sm">
                <span className="font-medium">
                  {label}
                  {required && " *"}
                </span>
                <Input
                  required={!!required}
                  type={["dob", "regDate"].includes(key) ? "date" : "text"}
                  inputMode={
                    ["motherAge", "birthWeightKg", "birthLengthCm"].includes(key)
                      ? "decimal"
                      : "text"
                  }
                  value={form[key as keyof typeof form] as string}
                  onChange={(e) => set(key, e.target.value)}
                />
              </label>
            ))}
            <label className="space-y-1 text-sm">
              <span className="font-medium">Sex</span>
              <select
                className="h-10 w-full rounded-md border bg-background px-3"
                value={form.sex}
                onChange={(e) => set("sex", e.target.value)}
              >
                <option value="F">Female</option>
                <option value="M">Male</option>
              </select>
            </label>
            <label className="space-y-1 text-sm">
              <span className="font-medium">Breastfed within first hour</span>
              <select
                className="h-10 w-full rounded-md border bg-background px-3"
                value={form.bfFirstHour}
                onChange={(e) => set("bfFirstHour", e.target.value)}
              >
                <option value="YES">Yes</option>
                <option value="NO">No</option>
              </select>
            </label>
            <label className="space-y-1 text-sm">
              <span className="font-medium">Congenital hypothyroidism screening</span>
              <select
                className="h-10 w-full rounded-md border bg-background px-3"
                value={form.hypothyroidScreened}
                onChange={(e) => set("hypothyroidScreened", e.target.value)}
              >
                <option value="YES">Screened</option>
                <option value="NO">Not screened</option>
              </select>
            </label>
          </div>
          <label className="block space-y-1 text-sm">
            <span className="font-medium">Special care reasons (one per line)</span>
            <textarea
              className="min-h-24 w-full rounded-md border bg-background p-3"
              value={form.specialCareReasons}
              onChange={(e) => set("specialCareReasons", e.target.value)}
            />
          </label>
          <label className="block space-y-1 text-sm">
            <span className="font-medium">Additional birth observations</span>
            <textarea
              className="min-h-20 w-full rounded-md border bg-background p-3"
              value={form.observations}
              onChange={(e) => set("observations", e.target.value)}
            />
          </label>
          {error && (
            <p role="alert" className="text-sm text-destructive">
              {error}
            </p>
          )}
          <div className="flex justify-end gap-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => void navigate({ to: "/midwife/children" })}
            >
              Cancel
            </Button>
            <Button type="submit">Save preview record</Button>
          </div>
        </form>
      </Panel>
    </>
  );
}
