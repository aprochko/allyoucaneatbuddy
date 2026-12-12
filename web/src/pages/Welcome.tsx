import { useState } from "react";
import { useMe, useSaveProfile } from "../api/hooks";
import type { ProfileInput } from "../api/types";
import { Card, Screen } from "../components/Screen";
import { t } from "../i18n";
import { ageOf, BodyForm, ErrorLine, GoalForm } from "./Family";

/** First start: the signed-in person tells about themselves, then answers the goal questionnaire. */
export function Welcome() {
  const { data: me } = useMe();
  const save = useSaveProfile();
  const [body, setBody] = useState<ProfileInput | null>(null);
  return (
    <Screen title={t("welcome.title")}>
      {!body ? (
        <>
          <Card className="mb-4">
            <p>{t("welcome.lead")}</p>
          </Card>
          <BodyForm initial={null} fixedName={me?.name === "Админ" ? "" : me?.name} onSubmit={setBody} submitLabel={t("welcome.next")} />
        </>
      ) : (
        <>
          <GoalForm
            female={body.sex === "FEMALE"}
            teen={ageOf(body.birthDate) < 18}
            title={t("goal.title")}
            initial={null}
            busy={save.isPending}
            onBack={() => setBody(null)}
            onSubmit={(goal) => save.mutate({ input: { ...body, self: true, goal } })}
          />
          <ErrorLine error={save.error} />
        </>
      )}
    </Screen>
  );
}
