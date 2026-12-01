import { Button, Modal, ModalBody, ModalFooter, ModalHeader, Typography } from "@jahia/moonstone";
import { useTranslation } from "react-i18next";
import { NAMESPACE } from "../i18n.ts";

type DeleteReportModalProps = Readonly<{
  isOpen: boolean;
  onDelete: () => void;
  onClose: () => void;
}>;

export const DeleteReportModal = ({ isOpen, onDelete, onClose }: DeleteReportModalProps) => {
  const { t } = useTranslation(NAMESPACE);

  return (
      <Modal isOpen={isOpen} size="small" data-sel-role="report-delete-modal" onOpenChange={open => !open && onClose()}>
          <>
              <ModalHeader title={t("report.delete.title")}/>
              <ModalBody>
                  <Typography>{t("report.delete.text")}</Typography>
              </ModalBody>
              <ModalFooter>
                  <Button variant="ghost" label={t("report.delete.cancel")} data-sel-role="report-delete-cancel" onClick={onClose}/>
                  <Button
            variant="default"
            color="danger"
            label={t("report.delete.confirm")}
            data-sel-role="report-delete-confirm"
            onClick={onDelete}
          />
              </ModalFooter>
          </>
      </Modal>
  );
};
