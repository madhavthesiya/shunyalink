import type { Metadata } from "next";
import { AuthPage } from "@/components/auth-page";
import { ReportForm } from "@/components/report-form";

export const metadata: Metadata = {
  title: "Report a link | ShunyaLink",
  description: "If a ShunyaLink took you somewhere harmful, tell us and we'll check it again straight away.",
};

export default function ReportPage() {
  return (
    <AuthPage title="Report a link">
      <p className="text-lg">If a ShunyaLink took you somewhere harmful, tell us. We&apos;ll check it again straight away. You don&apos;t need an account.</p>
      <ReportForm />
    </AuthPage>
  );
}
